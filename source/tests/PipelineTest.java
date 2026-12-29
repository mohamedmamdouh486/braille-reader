import com.mohamed.braille.BrailleOcr;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the exact pipeline used by the Android app on real Braille photos from the
 * open Angelina dataset and reports character-level accuracy against the dataset
 * annotations. Everything except the camera, TTS and the Android UI is exercised.
 */
public class PipelineTest {

    public static void main(String[] args) throws Exception {
        String listFile = args[0];
        String det = args[1];
        String cls = args[2];
        BrailleOcr ocr = new BrailleOcr(det, cls, 2);
        List<String> imgs = new ArrayList<String>();
        BufferedReader br = new BufferedReader(new FileReader(listFile));
        String line;
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (!line.isEmpty()) imgs.add(line);
        }
        br.close();

        long gtTotal = 0, correct = 0, matched = 0, predTotal = 0;
        long msTotal = 0;
        for (String path : imgs) {
            File f = new File(path);
            String csv = path.substring(0, path.length() - 4) + ".csv";
            if (!new File(csv).exists()) continue;
            BufferedImage img = ImageIO.read(f);
            int w = img.getWidth(), h = img.getHeight();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);

            long t0 = System.currentTimeMillis();
            BrailleOcr.Result r = ocr.recognize(px, w, h);
            msTotal += System.currentTimeMillis() - t0;

            List<float[]> gt = readCsv(csv, w, h);
            gtTotal += gt.size();
            predTotal += r.cells.size();
            boolean[] used = new boolean[gt.size()];
            for (BrailleOcr.Cell c : r.cells) {
                float best = 0;
                int bi = -1;
                for (int i = 0; i < gt.size(); i++) {
                    if (used[i]) continue;
                    float v = iou(c, gt.get(i));
                    if (v > best) { best = v; bi = i; }
                }
                if (best >= 0.5f && bi >= 0) {
                    used[bi] = true;
                    matched++;
                    if ((int) gt.get(bi)[4] == c.pattern) correct++;
                }
            }
            System.out.printf("%s gt=%d pred=%d correct=%d%n", f.getName(), gt.size(), r.cells.size(), 0);
        }
        System.out.printf("TOTAL images=%d gtCells=%d predCells=%d matched=%d correct=%d%n",
                imgs.size(), gtTotal, predTotal, matched, correct);
        System.out.printf("charAccuracy=%.1f%% precision=%.1f%% recall=%.1f%% avgMs=%.0f%n",
                100.0 * correct / Math.max(1, gtTotal),
                100.0 * correct / Math.max(1, predTotal),
                100.0 * matched / Math.max(1, gtTotal),
                (double) msTotal / Math.max(1, imgs.size()));
        ocr.close();
    }

    static List<float[]> readCsv(String path, int w, int h) throws Exception {
        List<float[]> out = new ArrayList<float[]>();
        BufferedReader br = new BufferedReader(new FileReader(path));
        String line;
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] p = line.split(";");
            if (p.length < 5) continue;
            out.add(new float[]{
                    Float.parseFloat(p[0]) * w, Float.parseFloat(p[1]) * h,
                    Float.parseFloat(p[2]) * w, Float.parseFloat(p[3]) * h,
                    Integer.parseInt(p[4].trim())});
        }
        br.close();
        return out;
    }

    static float iou(BrailleOcr.Cell c, float[] g) {
        float ix1 = Math.max(c.x1, g[0]), iy1 = Math.max(c.y1, g[1]);
        float ix2 = Math.min(c.x2, g[2]), iy2 = Math.min(c.y2, g[3]);
        float iw = Math.max(0, ix2 - ix1), ih = Math.max(0, iy2 - iy1);
        float inter = iw * ih;
        float ua = (c.x2 - c.x1) * (c.y2 - c.y1) + (g[2] - g[0]) * (g[3] - g[1]) - inter;
        return ua > 0 ? inter / ua : 0;
    }
}
