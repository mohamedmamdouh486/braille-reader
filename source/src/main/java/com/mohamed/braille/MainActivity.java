package com.mohamed.braille;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * قارئ برايل — شاشة واحدة: صورة من الكاميرا أو من الملفات، ثم نص عربي مقروء بالصوت.
 * كل عنصر له وصف واضح لقارئ الشاشة، والنص بيتقرأ تلقائيًا بعد كل قراءة.
 */
public class MainActivity extends Activity {

    /** روابط ملف النموذج (يتنزّل مرة واحدة عند أول تشغيل، وبعدها التطبيق شغال أوفلاين). */

    private TextView status;
    private TextView result;
    private Button captureBtn, pickBtn, speakBtn, copyBtn, shareBtn;
    private ProgressBar progress;

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String lastText = "";

    private BrailleOcr ocr;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private File photoFile;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildUi();
        initTts();
        ensureModel();
    }

    // ------------------------------------------------------------------ UI

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.setBackgroundColor(Color.WHITE);

        TextView title = new TextView(this);
        title.setText(R.string.app_title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTextColor(Color.BLACK);
        title.setGravity(Gravity.CENTER);
        title.setContentDescription(getString(R.string.app_title));
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        status.setTextColor(Color.DKGRAY);
        status.setPadding(0, dp(8), 0, dp(8));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        captureBtn = bigButton(R.string.btn_capture, new View.OnClickListener() {
            public void onClick(View v) { takePhoto(); }
        });
        root.addView(captureBtn);

        pickBtn = bigButton(R.string.btn_pick, new View.OnClickListener() {
            public void onClick(View v) { pickPhoto(); }
        });
        root.addView(pickBtn);

        speakBtn = bigButton(R.string.btn_speak, new View.OnClickListener() {
            public void onClick(View v) { speak(lastText); }
        });
        root.addView(speakBtn);

        copyBtn = bigButton(R.string.btn_copy, new View.OnClickListener() {
            public void onClick(View v) { copyText(); }
        });
        root.addView(copyBtn);

        shareBtn = bigButton(R.string.btn_share, new View.OnClickListener() {
            public void onClick(View v) { shareText(); }
        });
        root.addView(shareBtn);

        result = new TextView(this);
        result.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        result.setTextColor(Color.BLACK);
        result.setPadding(0, dp(16), 0, dp(16));
        result.setTextIsSelectable(true);
        result.setContentDescription(getString(R.string.result_hint));
        ScrollView sc = new ScrollView(this);
        sc.addView(result);
        root.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private Button bigButton(int textRes, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(textRes);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        btn.setMinHeight(dp(60));
        btn.setContentDescription(getString(textRes));
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        btn.setLayoutParams(lp);
        return btn;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ TTS

    private void initTts() {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            public void onInit(int statusCode) {
                if (statusCode == TextToSpeech.SUCCESS) {
                    int r = tts.setLanguage(new Locale("ar"));
                    ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
                    if (!ttsReady) {
                        tts.setLanguage(Locale.getDefault());
                        ttsReady = true;
                    }
                }
            }
        });
    }

    private void speak(String text) {
        if (text == null || text.trim().isEmpty()) {
            say(getString(R.string.nothing_to_say));
            return;
        }
        if (ttsReady && tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ocr");
        }
    }

    private void say(String text) {
        if (ttsReady && tts != null) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ui");
    }

    // ------------------------------------------------------- model + engine

    private void ensureModel() {
        captureBtn.setEnabled(false);
        pickBtn.setEnabled(false);
        initEngine();
    }

    private void initEngine() {
        status.setText(R.string.loading_engine);
        new Thread(new Runnable() {
            public void run() {
                try {
                    byte[] det = readAsset("braille_det.onnx");
                    byte[] cls = readAsset("cell_cls_int8.onnx");
                    ocr = new BrailleOcr(det, cls, 2);
                    ui.post(new Runnable() { public void run() {
                        status.setText(R.string.ready);
                        captureBtn.setEnabled(true);
                        pickBtn.setEnabled(true);
                        say(getString(R.string.ready));
                    }});
                } catch (final Throwable e) {
                    ui.post(new Runnable() { public void run() {
                        status.setText(getString(R.string.engine_failed, String.valueOf(e.getMessage())));
                        say(getString(R.string.engine_failed, String.valueOf(e.getMessage())));
                    }});
                }
            }
        }).start();
    }

    private byte[] readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(32 * 1024 * 1024);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    // -------------------------------------------------------------- capture

    private void takePhoto() {
        try {
            photoFile = new File(getCacheDir(), "braille_" + System.currentTimeMillis() + ".jpg");
            Uri uri = SimpleFileProvider.uriFor(this, photoFile);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(i, 101);
        } catch (Exception e) {
            status.setText(getString(R.string.camera_failed, String.valueOf(e.getMessage())));
        }
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, 102);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        try {
            Bitmap bmp;
            if (req == 101 && photoFile != null) {
                bmp = decodeDownscaled(photoFile.getAbsolutePath());
            } else if (req == 102 && data != null && data.getData() != null) {
                InputStream in = getContentResolver().openInputStream(data.getData());
                bmp = BitmapFactory.decodeStream(in);
                if (in != null) in.close();
            } else {
                return;
            }
            if (bmp == null) {
                status.setText(R.string.image_failed);
                return;
            }
            runOcr(bmp);
        } catch (Exception e) {
            status.setText(getString(R.string.image_failed_detail, String.valueOf(e.getMessage())));
        }
    }

    private Bitmap decodeDownscaled(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int scale = 1;
        while (Math.max(o.outWidth, o.outHeight) / scale > 2400) scale *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = scale;
        return BitmapFactory.decodeFile(path, o2);
    }

    private void runOcr(final Bitmap bmp) {
        if (ocr == null) {
            status.setText(R.string.engine_not_ready);
            say(getString(R.string.engine_not_ready));
            return;
        }
        status.setText(R.string.reading);
        say(getString(R.string.reading));
        progress.setVisibility(View.VISIBLE);
        new Thread(new Runnable() {
            public void run() {
                try {
                    int w = bmp.getWidth(), h = bmp.getHeight();
                    int[] px = new int[w * h];
                    bmp.getPixels(px, 0, w, 0, 0, w, h);
                    final BrailleOcr.Result r = ocr.recognize(px, w, h);
                    final String text = r.text().trim();
                    ui.post(new Runnable() { public void run() {
                        progress.setVisibility(View.GONE);
                        lastText = text;
                        if (text.isEmpty()) {
                            result.setText(R.string.no_braille);
                            status.setText(R.string.no_braille);
                            say(getString(R.string.no_braille));
                        } else {
                            result.setText(text);
                            status.setText(getString(R.string.done, r.cellCount));
                            speak(text);
                        }
                    }});
                } catch (final Throwable e) {
                    ui.post(new Runnable() { public void run() {
                        progress.setVisibility(View.GONE);
                        status.setText(getString(R.string.read_failed, String.valueOf(e.getMessage())));
                        say(getString(R.string.read_failed, String.valueOf(e.getMessage())));
                    }});
                }
            }
        }).start();
    }

    // -------------------------------------------------------------- actions

    private void copyText() {
        if (lastText == null || lastText.isEmpty()) {
            say(getString(R.string.nothing_to_copy));
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("braille", lastText));
        status.setText(R.string.copied);
        say(getString(R.string.copied));
    }

    private void shareText() {
        if (lastText == null || lastText.isEmpty()) {
            say(getString(R.string.nothing_to_copy));
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, lastText);
        startActivity(Intent.createChooser(i, getString(R.string.btn_share)));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (ocr != null) ocr.close();
    }
}
