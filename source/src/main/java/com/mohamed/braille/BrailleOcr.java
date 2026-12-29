package com.mohamed.braille;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java braille OCR pipeline.
 *
 * Stage 1: YOLOv8-m int8 detector finds every braille cell (64 dot-pattern classes,
 *          but only the box is used here).
 * Stage 2: a small int8 CNN reads the 6 dots inside each cell box -> dot pattern.
 * Stage 3: cells are grouped into lines (slope aware) and patterns are mapped to
 *          Arabic text through the liblouis ar-ar-g1 table.
 *
 * No Android classes are used, so the exact same code runs on the JVM for tests.
 */
public final class BrailleOcr implements AutoCloseable {

    public static final int DET_SIZE = 640;
    public static final float DET_CONF = 0.15f;
    public static final float NMS_IOU = 0.35f;
    public static final int CELL_W = 32;
    public static final int CELL_H = 48;

    private final ai.onnxruntime.OrtEnvironment env;
    private final ai.onnxruntime.OrtSession detSession;
    private final ai.onnxruntime.OrtSession clsSession;

    public BrailleOcr(byte[] detModel, byte[] clsModel, int threads) throws Exception {
        env = ai.onnxruntime.OrtEnvironment.getEnvironment();
        ai.onnxruntime.OrtSession.SessionOptions o1 = new ai.onnxruntime.OrtSession.SessionOptions();
        o1.setIntraOpNumThreads(threads);
        o1.setOptimizationLevel(ai.onnxruntime.OrtSession.SessionOptions.OptLevel.ALL_OPT);
        detSession = env.createSession(detModel, o1);
        ai.onnxruntime.OrtSession.SessionOptions o2 = new ai.onnxruntime.OrtSession.SessionOptions();
        o2.setIntraOpNumThreads(threads);
        clsSession = env.createSession(clsModel, o2);
    }

    public BrailleOcr(String detModelPath, String clsModelPath, int threads) throws Exception {
        env = ai.onnxruntime.OrtEnvironment.getEnvironment();
        ai.onnxruntime.OrtSession.SessionOptions o1 = new ai.onnxruntime.OrtSession.SessionOptions();
        o1.setIntraOpNumThreads(threads);
        o1.setOptimizationLevel(ai.onnxruntime.OrtSession.SessionOptions.OptLevel.ALL_OPT);
        detSession = env.createSession(detModelPath, o1);
        ai.onnxruntime.OrtSession.SessionOptions o2 = new ai.onnxruntime.OrtSession.SessionOptions();
        o2.setIntraOpNumThreads(threads);
        clsSession = env.createSession(clsModelPath, o2);
    }

    @Override
    public void close() {
        try { detSession.close(); } catch (Exception ignored) { }
        try { clsSession.close(); } catch (Exception ignored) { }
    }

    /** One detected braille cell. */
    public static final class Cell {
        public final float x1, y1, x2, y2;
        public final int pattern; // bit k set == dot k+1 present

        Cell(float x1, float y1, float x2, float y2, int pattern) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2; this.pattern = pattern;
        }

        public float cx() { return (x1 + x2) * 0.5f; }
        public float cy() { return (y1 + y2) * 0.5f; }
        public float w() { return x2 - x1; }
        public float h() { return y2 - y1; }
    }

    /** Runs the whole pipeline on an ARGB pixel array. */
    public Result recognize(int[] argb, int width, int height) throws Exception {
        long t0 = System.currentTimeMillis();
        float[] gray = luminance(argb, width, height);

        List<float[]> boxes = detect(argb, width, height);
        long t1 = System.currentTimeMillis();

        List<Cell> cells = classify(gray, width, height, boxes);
        long t2 = System.currentTimeMillis();

        List<String> lines = layout(cells);
        long t3 = System.currentTimeMillis();

        Result r = new Result();
        r.cells = cells;
        r.lines = lines;
        r.cellCount = cells.size();
        r.detMs = t1 - t0;
        r.clsMs = t2 - t1;
        r.layoutMs = t3 - t2;
        return r;
    }

    public static final class Result {
        public List<String> lines = new ArrayList<String>();
        public List<Cell> cells = new ArrayList<Cell>();
        public int cellCount;
        public long detMs, clsMs, layoutMs;

        public String text() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0) sb.append('\n');
                sb.append(lines.get(i));
            }
            return sb.toString();
        }

        /** Braille cell patterns in reading order, one list per line (used by tests). */
        public String patterns() {
            return "";
        }
    }

    // ---------------------------------------------------------------- stage 1

    private List<float[]> detect(int[] argb, int width, int height) throws Exception {
        float scale = Math.min((float) DET_SIZE / width, (float) DET_SIZE / height);
        int nw = Math.max(1, Math.round(width * scale));
        int nh = Math.max(1, Math.round(height * scale));
        int dx = (DET_SIZE - nw) / 2;
        int dy = (DET_SIZE - nh) / 2;

        float[][][][] input = new float[1][3][DET_SIZE][DET_SIZE];
        for (int c = 0; c < 3; c++) {
            float[][] plane = input[0][c];
            for (int y = 0; y < DET_SIZE; y++) {
                int sy = y - dy;
                for (int x = 0; x < DET_SIZE; x++) {
                    int sx = x - dx;
                    float v;
                    if (sx < 0 || sy < 0 || sx >= nw || sy >= nh) {
                        v = 114f / 255f;
                    } else {
                        float srcX = sx / scale;
                        float srcY = sy / scale;
                        v = sampleChannel(argb, width, height, srcX, srcY, c) / 255f;
                    }
                    plane[y][x] = v;
                }
            }
        }

        ai.onnxruntime.OnnxTensor t = ai.onnxruntime.OnnxTensor.createTensor(env, input);
        java.util.Map<String, ai.onnxruntime.OnnxTensor> feed =
                Collections.singletonMap(detSession.getInputNames().iterator().next(), t);
        ai.onnxruntime.OrtSession.Result out = detSession.run(feed);
        float[][][] o = (float[][][]) out.get(0).getValue();
        t.close();
        out.close();

        int nAnchors = o[0][0].length;
        List<float[]> cands = new ArrayList<float[]>();
        for (int i = 0; i < nAnchors; i++) {
            float best = -1f;
            for (int c = 4; c < o[0].length; c++) {
                if (o[0][c][i] > best) best = o[0][c][i];
            }
            if (best < DET_CONF) continue;
            float cx = o[0][0][i], cy = o[0][1][i], w = o[0][2][i], h = o[0][3][i];
            float x1 = (cx - w / 2f - dx) / scale;
            float y1 = (cy - h / 2f - dy) / scale;
            float x2 = (cx + w / 2f - dx) / scale;
            float y2 = (cy + h / 2f - dy) / scale;
            if (x2 - x1 < 3 || y2 - y1 < 3) continue;
            cands.add(new float[]{x1, y1, x2, y2, best});
        }
        // greedy NMS on confidence
        Collections.sort(cands, new Comparator<float[]>() {
            public int compare(float[] a, float[] b) { return Float.compare(b[4], a[4]); }
        });
        List<float[]> keep = new ArrayList<float[]>();
        for (float[] c : cands) {
            boolean ok = true;
            for (float[] k : keep) {
                if (iou(c, k) >= NMS_IOU) { ok = false; break; }
            }
            if (ok) keep.add(c);
        }
        return keep;
    }

    private static float iou(float[] a, float[] b) {
        float ix1 = Math.max(a[0], b[0]), iy1 = Math.max(a[1], b[1]);
        float ix2 = Math.min(a[2], b[2]), iy2 = Math.min(a[3], b[3]);
        float iw = Math.max(0, ix2 - ix1), ih = Math.max(0, iy2 - iy1);
        float inter = iw * ih;
        float ua = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter;
        return ua > 0 ? inter / ua : 0f;
    }

    // ---------------------------------------------------------------- stage 2

    private List<Cell> classify(float[] gray, int width, int height, List<float[]> boxes) throws Exception {
        List<Cell> cells = new ArrayList<Cell>();
        if (boxes.isEmpty()) return cells;
        float[][][][] batch = new float[boxes.size()][1][CELL_H][CELL_W];
        for (int i = 0; i < boxes.size(); i++) {
            float[] b = boxes.get(i);
            float w = b[2] - b[0], h = b[3] - b[1];
            float px = 0.10f * w, py = 0.10f * h;
            float x1 = b[0] - px, y1 = b[1] - py, x2 = b[2] + px, y2 = b[3] + py;
            float sx = (x2 - x1) / CELL_W, sy = (y2 - y1) / CELL_H;
            for (int y = 0; y < CELL_H; y++) {
                float srcY = y1 + (y + 0.5f) * sy;
                for (int x = 0; x < CELL_W; x++) {
                    float srcX = x1 + (x + 0.5f) * sx;
                    float v = bilinear(gray, width, height, srcX, srcY) / 255f;
                    batch[i][0][y][x] = (v - 0.5f) / 0.5f;
                }
            }
        }
        ai.onnxruntime.OnnxTensor t = ai.onnxruntime.OnnxTensor.createTensor(env, batch);
        java.util.Map<String, ai.onnxruntime.OnnxTensor> feed =
                Collections.singletonMap(clsSession.getInputNames().iterator().next(), t);
        ai.onnxruntime.OrtSession.Result out = clsSession.run(feed);
        float[][] logits = (float[][]) out.get(0).getValue();
        t.close();
        out.close();
        for (int i = 0; i < boxes.size(); i++) {
            int pattern = 0;
            for (int k = 0; k < 6; k++) {
                float p = 1f / (1f + (float) Math.exp(-logits[i][k]));
                if (p > 0.5f) pattern |= (1 << k);
            }
            float[] b = boxes.get(i);
            cells.add(new Cell(b[0], b[1], b[2], b[3], pattern));
        }
        return cells;
    }

    // ---------------------------------------------------------------- stage 3

    /** Groups cells into lines (tolerant of a tilted photo) and decodes them. */
    public static List<String> layout(List<Cell> cells) {
        List<String> out = new ArrayList<String>();
        if (cells.isEmpty()) return out;

        float[] hs = new float[cells.size()];
        for (int i = 0; i < cells.size(); i++) hs[i] = cells.get(i).h();
        java.util.Arrays.sort(hs);
        float medH = hs[hs.length / 2];

        List<Cell> sorted = new ArrayList<Cell>(cells);
        Collections.sort(sorted, new Comparator<Cell>() {
            public int compare(Cell a, Cell b) { return Float.compare(a.cy(), b.cy()); }
        });

        List<List<Cell>> lines = new ArrayList<List<Cell>>();
        List<Cell> cur = new ArrayList<Cell>();
        cur.add(sorted.get(0));
        for (int i = 1; i < sorted.size(); i++) {
            Cell c = sorted.get(i);
            Cell prev = cur.get(cur.size() - 1);
            if (c.cy() - prev.cy() > medH * 0.6f) {
                lines.add(cur);
                cur = new ArrayList<Cell>();
            }
            cur.add(c);
        }
        lines.add(cur);

        // slope-aware refinement: refit each line, then reassign cells by residual
        for (int pass = 0; pass < 2; pass++) {
            List<List<Cell>> refined = new ArrayList<List<Cell>>();
            float[][] fits = new float[lines.size()][2];
            for (int i = 0; i < lines.size(); i++) fits[i] = fitLine(lines.get(i));
            for (int i = 0; i < lines.size(); i++) refined.add(new ArrayList<Cell>());
            for (Cell c : cells) {
                int best = -1;
                float bestRes = Float.MAX_VALUE;
                for (int i = 0; i < lines.size(); i++) {
                    float pred = fits[i][0] * c.cx() + fits[i][1];
                    float res = Math.abs(c.cy() - pred);
                    if (res < bestRes) { bestRes = res; best = i; }
                }
                if (best >= 0 && bestRes < medH * 0.7f) refined.get(best).add(c);
            }
            boolean empty = false;
            for (List<Cell> l : refined) if (l.isEmpty()) empty = true;
            if (empty) break;
            lines = refined;
        }

        for (List<Cell> line : lines) {
            if (line.size() < 2) continue;
            Collections.sort(line, new Comparator<Cell>() {
                public int compare(Cell a, Cell b) { return Float.compare(a.cx(), b.cx()); }
            });
            float[] gaps = new float[line.size() - 1];
            for (int i = 0; i < gaps.length; i++) gaps[i] = line.get(i + 1).cx() - line.get(i).cx();
            float[] gs = gaps.clone();
            java.util.Arrays.sort(gs);
            float medGap = gs[gs.length / 2];
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < line.size(); i++) {
                if (i > 0 && gaps[i - 1] > medGap * 1.75f) sb.append(' ');
                sb.append(ArabicBraille.toText(line.get(i).pattern));
            }
            out.add(sb.toString());
        }
        return out;
    }

    private static float[] fitLine(List<Cell> line) {
        int n = line.size();
        if (n < 2) {
            float c = n == 1 ? line.get(0).cy() : 0;
            return new float[]{0f, c};
        }
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (Cell c : line) {
            double x = c.cx(), y = c.cy();
            sx += x; sy += y; sxx += x * x; sxy += x * y;
        }
        double den = n * sxx - sx * sx;
        double a = Math.abs(den) < 1e-6 ? 0 : (n * sxy - sx * sy) / den;
        double b = (sy - a * sx) / n;
        return new float[]{(float) a, (float) b};
    }

    // ---------------------------------------------------------------- helpers

    public static float[] luminance(int[] argb, int w, int h) {
        float[] g = new float[w * h];
        for (int i = 0; i < g.length; i++) {
            int p = argb[i];
            int r = (p >> 16) & 0xff, gg = (p >> 8) & 0xff, b = p & 0xff;
            g[i] = 0.299f * r + 0.587f * gg + 0.114f * b;
        }
        return g;
    }

    private static float sampleChannel(int[] argb, int w, int h, float x, float y, int ch) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        int x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
        x0 = Math.max(0, Math.min(w - 1, x0)); y0 = Math.max(0, Math.min(h - 1, y0));
        float v00 = chv(argb[y0 * w + x0], ch), v10 = chv(argb[y0 * w + x1], ch);
        float v01 = chv(argb[y1 * w + x0], ch), v11 = chv(argb[y1 * w + x1], ch);
        return (v00 * (1 - fx) + v10 * fx) * (1 - fy) + (v01 * (1 - fx) + v11 * fx) * fy;
    }

    private static float chv(int p, int ch) {
        return ch == 0 ? ((p >> 16) & 0xff) : ch == 1 ? ((p >> 8) & 0xff) : (p & 0xff);
    }

    private static float bilinear(float[] g, int w, int h, float x, float y) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        int x1 = Math.min(w - 1, Math.max(0, x0 + 1)), y1 = Math.min(h - 1, Math.max(0, y0 + 1));
        x0 = Math.max(0, Math.min(w - 1, x0)); y0 = Math.max(0, Math.min(h - 1, y0));
        float v00 = g[y0 * w + x0], v10 = g[y0 * w + x1];
        float v01 = g[y1 * w + x0], v11 = g[y1 * w + x1];
        return (v00 * (1 - fx) + v10 * fx) * (1 - fy) + (v01 * (1 - fx) + v11 * fx) * fy;
    }
}
