package vn.datletv.hub;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.*;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private TextToSpeech tts;
    private SpeechRecognizer recognizer;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        webView = new WebView(this);
        webView.setBackgroundColor(0xFF060B18);
        setContentView(webView);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        webView.addJavascriptInterface(new DatLeTVBridge(), "DatLeTVBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                open(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                return true;
            }
        });
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) tts.setLanguage(new Locale("vi", "VN"));
        });
        webView.loadUrl("file:///android_asset/www/index.html");
        immersive();
    }

    private boolean open(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void js(String code) {
        webView.evaluateJavascript(code, null);
    }

    private void listen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 101);
            js("window.onVoiceResult('')");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            js("window.onVoiceResult('')");
            return;
        }
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            public void onResults(Bundle b) {
                java.util.ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String text = r == null || r.isEmpty() ? "" : r.get(0);
                js("window.onVoiceResult(" + JSONObject.quote(text) + ")");
            }
            public void onError(int e) { js("window.onVoiceResult('')"); }
            public void onReadyForSpeech(Bundle b) {}
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float v) {}
            public void onBufferReceived(byte[] b) {}
            public void onEndOfSpeech() {}
            public void onPartialResults(Bundle b) {}
            public void onEvent(int t, Bundle b) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN");
        recognizer.startListening(i);
    }

    public class DatLeTVBridge {
        @JavascriptInterface
        public boolean isNativeApp() { return true; }

        @JavascriptInterface
        public boolean launchApp(String packages, String webUrl) {
            PackageManager pm = getPackageManager();
            for (String raw : packages.split(",")) {
                String p = raw.trim();
                if (p.isEmpty()) continue;
                Intent i = pm.getLeanbackLaunchIntentForPackage(p);
                if (i == null) i = pm.getLaunchIntentForPackage(p);
                if (i != null && open(i)) return true;
            }
            if (webUrl != null && !webUrl.isEmpty()) open(new Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)));
            return false;
        }

        @JavascriptInterface
        public void openKaraokeQuery(String query, String packages) {
            Uri url = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query));
            for (String p : packages.split(",")) {
                if (open(new Intent(Intent.ACTION_VIEW, url).setPackage(p.trim()))) return;
            }
            open(new Intent(Intent.ACTION_VIEW, url));
        }

        @JavascriptInterface
        public String listApps() {
            JSONArray out = new JSONArray();
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
            list.sort(new ResolveInfo.DisplayNameComparator(pm));
            for (ResolveInfo r : list) {
                try {
                    Drawable d = r.loadIcon(pm);
                    Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                    d.setBounds(0, 0, 96, 96);
                    d.draw(new Canvas(b));
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.PNG, 100, bytes);
                    out.put(new JSONObject()
                            .put("name", r.loadLabel(pm).toString())
                            .put("pkg", r.activityInfo.packageName)
                            .put("icon", "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)));
                } catch (Exception ignored) {}
            }
            return out.toString();
        }

        @JavascriptInterface
        public String getStatus() {
            try {
                Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                        / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                boolean charging = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                String net = "Mất mạng";
                ConnectivityManager cm = getSystemService(ConnectivityManager.class);
                NetworkCapabilities c = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (c != null) net = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                        : c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "Mạng dây" : "Di động";
                return new JSONObject().put("battery", level).put("charging", charging).put("net", net).toString();
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void speak(String text) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "datletv");
        }

        @JavascriptInterface
        public void startVoice() { runOnUiThread(MainActivity.this::listen); }

        @JavascriptInterface
        public void openHomeSettings() { open(new Intent(Settings.ACTION_HOME_SETTINGS)); }

        @JavascriptInterface
        public void exitApp() { runOnUiThread(MainActivity.this::finishAndRemoveTask); }
    }

    private void immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(5894);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) immersive();
    }

    @Override
    public void onBackPressed() { js("window.onAndroidBack && window.onAndroidBack()"); }

    @Override
    protected void onDestroy() {
        if (tts != null) tts.shutdown();
        if (recognizer != null) recognizer.destroy();
        webView.destroy();
        super.onDestroy();
    }
}
