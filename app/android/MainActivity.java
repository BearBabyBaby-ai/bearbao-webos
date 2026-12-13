package com.bearbaby.webos;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import com.getcapacitor.BridgeActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import org.json.JSONObject;

/* 手機實體返回鍵：由 APP 本身攔下，問頁面（window.__wbBack）。
   頁面回 home＝已退回上一層；只有頁面明確回 exit（已在首頁）才離開 APP。
   一鍵複製內容轉圖片：頁面呼叫 BosNative.copyImage(PNG base64)，由 APP 放進手機剪貼簿。
   相簿分享：頁面呼叫 BosNative.shareImage(base64, 類型, 檔名)，由 APP 打開手機的分享選單，分享照片本身。
   語音輸入：頁面呼叫 BosNative.voiceStart()／voiceStop()；第一次會請使用者授權麥克風，用手機的語音辨識（中文），
   結果回傳給頁面 window.__voice(類型, 文字)：start 開始聽、part 聽到一半、final 結果、err 錯誤、deny 沒授權、end 結束。 */
public class MainActivity extends BridgeActivity {
    private ActivityResultLauncher<String> micPerm;
    private ActivityResultLauncher<Intent> voiceAct;
    private SpeechRecognizer sr;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        micPerm = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) startVoice(); else voiceJs("deny", "");
        });
        voiceAct = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            ArrayList<String> m = r.getData() != null ? r.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
            if (r.getResultCode() == RESULT_OK && m != null && !m.isEmpty()) voiceJs("final", m.get(0)); else voiceJs("end", "");
        });
        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().addJavascriptInterface(new BosNative(), "BosNative");
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView w = getBridge() != null ? getBridge().getWebView() : null;
                if (w == null) { finish(); return; }
                w.evaluateJavascript(
                    "(function(){try{return window.__wbBack?window.__wbBack():'none'}catch(e){return 'err'}})()",
                    v -> {
                        if (v != null && v.contains("home")) return;
                        if (v != null && v.contains("exit")) { finish(); return; }
                        if (v != null && v.contains("err")) return;
                        if (w.canGoBack()) { w.goBack(); return; }
                        finish();
                    });
            }
        });
    }

    @Override
    public void onDestroy() {
        if (sr != null) { try { sr.destroy(); } catch (Exception e) { } sr = null; }
        super.onDestroy();
    }

    private void voiceJs(String type, String text) {
        runOnUiThread(() -> {
            WebView w = getBridge() != null ? getBridge().getWebView() : null;
            if (w == null) return;
            w.evaluateJavascript("window.__voice&&window.__voice(" + JSONObject.quote(type) + "," + JSONObject.quote(text == null ? "" : text) + ")", null);
        });
    }

    private Intent voiceIntent() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-TW");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-TW");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "跟熊寶說…");
        return i;
    }

    private void startVoice() {
        runOnUiThread(() -> {
            try {
                if (!SpeechRecognizer.isRecognitionAvailable(MainActivity.this)) {
                    voiceJs("start", "");
                    voiceAct.launch(voiceIntent());
                    return;
                }
                if (sr == null) {
                    sr = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
                    sr.setRecognitionListener(new RecognitionListener() {
                        @Override public void onReadyForSpeech(Bundle b) { voiceJs("start", ""); }
                        @Override public void onBeginningOfSpeech() { }
                        @Override public void onRmsChanged(float v) { }
                        @Override public void onBufferReceived(byte[] b) { }
                        @Override public void onEndOfSpeech() { }
                        @Override public void onEvent(int t, Bundle b) { }
                        @Override public void onPartialResults(Bundle b) {
                            ArrayList<String> m = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (m != null && !m.isEmpty() && m.get(0) != null && !m.get(0).isEmpty()) voiceJs("part", m.get(0));
                        }
                        @Override public void onResults(Bundle b) {
                            ArrayList<String> m = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (m != null && !m.isEmpty() && m.get(0) != null && !m.get(0).isEmpty()) voiceJs("final", m.get(0));
                            else voiceJs("err", "沒有聽清楚，請再說一次");
                        }
                        @Override public void onError(int e) {
                            if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) voiceJs("deny", "");
                            else if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) voiceJs("err", "沒有聽清楚，請再說一次");
                            else if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) voiceJs("err", "語音辨識需要網路，請確認網路");
                            else if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) voiceJs("err", "語音辨識忙碌中，請再按一次");
                            else voiceJs("err", "語音輸入目前無法使用");
                        }
                    });
                }
                sr.startListening(voiceIntent());
            } catch (Exception ex) {
                voiceJs("err", "語音輸入目前無法使用");
            }
        });
    }

    public class BosNative {
        @JavascriptInterface
        public String voiceStart() {
            runOnUiThread(() -> {
                if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoice();
                else micPerm.launch(Manifest.permission.RECORD_AUDIO);
            });
            return "ok";
        }

        @JavascriptInterface
        public String voiceStop() {
            runOnUiThread(() -> { if (sr != null) { try { sr.stopListening(); } catch (Exception e) { } } });
            return "ok";
        }

        @JavascriptInterface
        public String copyImage(String b64) {
            try {
                byte[] png = Base64.decode(b64, Base64.DEFAULT);
                File dir = new File(getCacheDir(), "copy");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File f = new File(dir, "webos_" + System.currentTimeMillis() + ".png");
                FileOutputStream o = new FileOutputStream(f);
                o.write(png);
                o.close();
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newUri(getContentResolver(), "熊寶WebOS", u));
                return "ok";
            } catch (Exception e) {
                return "fail:" + e.getMessage();
            }
        }

        @JavascriptInterface
        public String shareImage(String b64, String mime, String name) {
            try {
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                if (n.isEmpty()) n = "photo.jpg";
                File f = new File(dir, n);
                FileOutputStream o = new FileOutputStream(f);
                o.write(data);
                o.close();
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType(mime == null || mime.isEmpty() ? "image/*" : mime);
                it.putExtra(Intent.EXTRA_STREAM, u);
                it.setClipData(ClipData.newRawUri("", u));
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent ch = Intent.createChooser(it, "分享照片");
                ch.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(ch));
                return "ok";
            } catch (Exception e) {
                return "fail:" + e.getMessage();
            }
        }
    }
}
