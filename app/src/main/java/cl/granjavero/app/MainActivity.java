package cl.granjavero.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int ELEGIR_ARCHIVO = 41;
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private ValueCallback<Uri[]> archivoCallback;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);

        web.addJavascriptInterface(new PuenteVoz(), "AndroidTTS");
        web.addJavascriptInterface(new PuenteApp(), "AndroidApp");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (archivoCallback != null) archivoCallback.onReceiveValue(null);
                archivoCallback = cb;
                try {
                    Intent i = params.createIntent();
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(i, ELEGIR_ARCHIVO);
                } catch (Exception e) {
                    archivoCallback = null;
                    return false;
                }
                return true;
            }
        });

        iniciarVoz();

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl("file:///android_asset/index.html");
    }

    private void iniciarVoz() {
        tts = new TextToSpeech(this, estado -> {
            if (estado != TextToSpeech.SUCCESS) return;
            Locale cl = new Locale("es", "CL");
            int r = tts.setLanguage(cl);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                r = tts.setLanguage(new Locale("es", "US"));
                if (r < 0) tts.setLanguage(new Locale("es", "ES"));
            }
            elegirVozFemenina();
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { avisarJs("start", id); }
                @Override public void onDone(String id) { avisarJs("end", id); }
                @Override public void onError(String id) { avisarJs("error", id); }
                @Override public void onStop(String id, boolean interrupted) { avisarJs("end", id); }
            });
            ttsListo = true;
            web.post(() -> web.evaluateJavascript("window.__ttsListo&&__ttsListo()", null));
        });
    }

    /** Prefiere una voz en español sin conexión y que no sea masculina. */
    private void elegirVozFemenina() {
        try {
            Voice mejor = null;
            int puntos = -999;
            for (Voice v : tts.getVoices()) {
                if (!"spa".equals(v.getLocale().getISO3Language())) continue;
                String n = v.getName().toLowerCase(Locale.ROOT);
                int p = 0;
                if (n.contains("female") || n.contains("#female")) p += 50;
                if (n.contains("male") && !n.contains("female")) p -= 50;
                if (!v.isNetworkConnectionRequired()) p += 20;
                String pais = v.getLocale().getCountry();
                if ("CL".equals(pais)) p += 15; else if ("US".equals(pais) || "MX".equals(pais)) p += 10;
                p += v.getQuality() / 100;
                if (p > puntos) { puntos = p; mejor = v; }
            }
            if (mejor != null) tts.setVoice(mejor);
        } catch (Exception ignored) { }
    }

    private void avisarJs(String tipo, String id) {
        web.post(() -> web.evaluateJavascript(
                "window.__ttsEvento&&__ttsEvento('" + tipo + "','" + id.replace("'", "") + "')", null));
    }

    private class PuenteVoz {
        @JavascriptInterface
        public void speak(String texto, float rate, float pitch, String id) {
            if (!ttsListo || texto == null) { avisarJs("end", id); return; }
            // La app web usa 0.68–0.82; en Android 1.0 es la velocidad normal.
            tts.setSpeechRate(Math.max(0.5f, Math.min(1.5f, rate * 1.05f)));
            tts.setPitch(Math.max(0.6f, Math.min(1.6f, pitch)));
            Bundle b = new Bundle();
            tts.speak(texto, TextToSpeech.QUEUE_ADD, b, id);
        }

        @JavascriptInterface
        public void stop() { if (tts != null) tts.stop(); }
    }

    private class PuenteApp {
        /** Recibe el avance desde la app web y actualiza el widget. */
        @JavascriptInterface
        public void avance(int estrellas, int juegosHoy, String fecha, String premio) {
            getSharedPreferences(WidgetAvance.PREFS, MODE_PRIVATE).edit()
                    .putInt("estrellas", estrellas).putInt("juegosHoy", juegosHoy)
                    .putString("fecha", fecha).putString("premio", premio == null ? "" : premio)
                    .apply();
            WidgetAvance.refrescar(MainActivity.this);
        }

        /** Guarda el respaldo en la carpeta Descargas. Devuelve un mensaje para la app. */
        @JavascriptInterface
        public String guardar(String nombre, String contenido) {
            byte[] datos = contenido.getBytes(StandardCharsets.UTF_8);
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, nombre);
                    cv.put(MediaStore.Downloads.MIME_TYPE, "application/json");
                    cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) throw new Exception("sin uri");
                    try (OutputStream os = getContentResolver().openOutputStream(uri)) { os.write(datos); }
                    return "Respaldo guardado en Descargas: " + nombre;
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    File f = new File(dir, nombre);
                    try (FileOutputStream os = new FileOutputStream(f)) { os.write(datos); }
                    return "Respaldo guardado en " + f.getAbsolutePath();
                }
            } catch (Exception e) {
                return "No se pudo guardar el respaldo.";
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == ELEGIR_ARCHIVO && archivoCallback != null) {
            archivoCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            archivoCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (tts != null) tts.stop();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) tts.shutdown();
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
