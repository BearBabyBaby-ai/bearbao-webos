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
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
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
import java.util.Locale;
import org.json.JSONObject;

/* 手機實體返回鍵：由 APP 本身攔下，問頁面（window.__wbBack）。
   頁面回 home＝已退回上一層；只有頁面明確回 exit（已在首頁）才離開 APP。
   一鍵複製內容轉圖片：頁面呼叫 BosNative.copyImage(PNG base64)，由 APP 放進手機剪貼簿。
   相簿分享：頁面呼叫 BosNative.shareImage(base64, 類型, 檔名)，由 APP 打開手機的分享選單，分享照片本身。
   語音輸入：頁面呼叫 BosNative.voiceStart()／voiceStop()；第一次會請使用者授權麥克風，用手機的語音辨識（中文），
   結果回傳給頁面 window.__voice(類型, 文字)：start 開始聽、part 聽到一半、final 結果、err 錯誤、deny 沒授權、end 結束。
   朗讀：BosNative.speak(文字)／stopSpeak()，用手機內建的文字轉語音（中文）。
   桌面小工具「熊寶貼心提醒」與鎖屏月曆（從熊寶系統搬來）：點小工具帶 xbView 開 APP，交給頁面 window.__bosView(項目)。
   背景通知：每天早上 7 點摘要、航班延誤取消、天氣風浪異常（BgNotify），不用開 APP。 */
public class MainActivity extends BridgeActivity {
    private ActivityResultLauncher<String> micPerm;
    private ActivityResultLauncher<Intent> voiceAct;
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private boolean ttsOk = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(BearLockPlugin.class);
        super.onCreate(savedInstanceState);
        try { LockCalendar.schedule(getApplicationContext()); } catch (Throwable e) { }
        try { BgNotify.scheduleMorning(getApplicationContext()); } catch (Throwable e) { }
        try { LockCalendar.refreshAsync(getApplicationContext()); } catch (Throwable e) { }
        try { ReminderWidget.refresh(getApplicationContext()); } catch (Throwable e) { }
        viewJs(getIntent(), 0);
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
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        viewJs(intent, 0);
    }

    @Override
    public void onPause() {
        super.onPause();
        try { ReminderWidget.refresh(getApplicationContext()); } catch (Throwable e) { }
        try { LockCalendar.refreshAsync(getApplicationContext()); } catch (Throwable e) { }
    }

    /* 點桌面小工具開 APP：等頁面準備好再交給 window.__bosView，最多試 12 次 */
    private void viewJs(final Intent intent, final int tries) {
        final String v = intent == null ? null : intent.getStringExtra("xbView");
        if (v == null || v.isEmpty() || tries > 12) return;
        WebView w = getBridge() != null ? getBridge().getWebView() : null;
        if (w == null) { new android.os.Handler(getMainLooper()).postDelayed(() -> viewJs(intent, tries + 1), 800); return; }
        w.postDelayed(() -> w.evaluateJavascript(
            "(function(){try{return window.__bosView?window.__bosView(" + JSONObject.quote(v) + "):'wait'}catch(e){return 'wait'}})()",
            r -> {
                if (r != null && r.contains("ok")) { intent.removeExtra("xbView"); return; }
                viewJs(intent, tries + 1);
            }), tries == 0 ? 1500 : 800);
    }

    @Override
    public void onDestroy() {
        if (sr != null) { try { sr.destroy(); } catch (Exception e) { } sr = null; }
        if (tts != null) { try { tts.shutdown(); } catch (Exception e) { } tts = null; }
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

    private String pendingSpeech = "";
    private String pendingSpeechId = "";

    private void speechComplete(String id) {
        if (id == null || !id.matches("[0-9]+")) return;
        runOnUiThread(() -> {
            WebView w = getBridge() != null ? getBridge().getWebView() : null;
            if (w != null) w.evaluateJavascript(
                "window.__wbTtsEnded&&window.__wbTtsEnded(" + id + ")", null);
        });
    }

    private void speakQueue(String text, String id) {
        int limit = Math.min(3800, TextToSpeech.getMaxSpeechInputLength());
        for (int pos = 0; pos < text.length();) {
            int end = Math.min(text.length(), pos + limit);
            if (end < text.length()) {
                int split = -1;
                for (int j = end - 1; j >= Math.max(pos + 1, end - 500); j--) {
                    if ("。！？；\n".indexOf(text.charAt(j)) >= 0) { split = j + 1; break; }
                }
                if (split != -1) end = split;
                else if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
            }
            String tag = "wb:" + id + (end == text.length() ? ":end" : ":part:" + pos);
            int result = tts.speak(text.substring(pos, end),
                pos == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, tag);
            if (result == TextToSpeech.ERROR) { tts.stop(); speechComplete(id); return; }
            pos = end;
        }
    }

    private void doSpeak(String text, String id) {
        if (text.isEmpty()) { speechComplete(id); return; }
        if (tts != null && ttsOk) { speakQueue(text, id); return; }
        pendingSpeech = text; pendingSpeechId = id;
        if (tts != null) return;
        tts = new TextToSpeech(getApplicationContext(), st -> {
            if (st != TextToSpeech.SUCCESS) {
                tts = null;
                speechComplete(pendingSpeechId);
                pendingSpeech = ""; pendingSpeechId = "";
                return;
            }
            int r = tts.setLanguage(Locale.TAIWAN);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                tts.setLanguage(Locale.CHINESE);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) {
                    if (id != null && id.startsWith("wb:") && id.endsWith(":end")) speechComplete(id.split(":")[1]);
                }
                @Override public void onError(String id) {
                    if (id != null && id.startsWith("wb:") && id.split(":").length > 1) speechComplete(id.split(":")[1]);
                }
            });
            ttsOk = true;
            String next = pendingSpeech, nextId = pendingSpeechId;
            pendingSpeech = ""; pendingSpeechId = "";
            if (!next.isEmpty()) speakQueue(next, nextId);
        });
    }

    public class BosNative {
        @JavascriptInterface
        public String speak(String text) { return speakLong(text, ""); }

        @JavascriptInterface
        public String speakLong(String text, String id) {
            runOnUiThread(() -> doSpeak(text == null ? "" : text, id == null ? "" : id));
            return "ok";
        }

        @JavascriptInterface
        public String stopSpeak() {
            runOnUiThread(() -> {
                pendingSpeech = ""; pendingSpeechId = "";
                if (tts != null) { try { tts.stop(); } catch (Exception e) { } }
            });
            return "ok";
        }

        /* 頁面告訴小工具「目前所在地區」（定位），小工具的風浪卡自動地區用 */
        @JavascriptInterface
        public String widgetArea(String auto) {
            try {
                WidgetData.prefs(MainActivity.this).edit().putString("xb.autoArea", auto == null ? "" : auto).apply();
                ReminderWidget.refresh(getApplicationContext());
            } catch (Throwable e) { }
            return "ok";
        }

        /* 頁面的提醒有新增或修改時，請小工具與鎖屏重新讀 */
        @JavascriptInterface
        public String widgetRefresh() {
            try {
                WidgetData.remAt = 0;
                WidgetData.calAt = 0;
                ReminderWidget.refresh(getApplicationContext());
                LockCalendar.refreshAsync(getApplicationContext());
            } catch (Throwable e) { }
            return "ok";
        }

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

        @JavascriptInterface
        public String saveFile(String b64, String mime, String name) {
            try {
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                if (n.isEmpty()) n = "file";
                if (android.os.Build.VERSION.SDK_INT < 29) return "fail:old";
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, n);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                Uri u = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) return "fail:insert";
                java.io.OutputStream o = getContentResolver().openOutputStream(u);
                o.write(data);
                o.close();
                return "ok";
            } catch (Exception e) {
                return "fail:" + e.getMessage();
            }
        }

        /* 分享到 LINE／Facebook（target line、fb；其他值打開分享選單）：檔案（圖片或其他）加上文字；沒有檔案只分享文字 */
        @JavascriptInterface
        public String shareTo(String json, String target, String text) {
            try {
                org.json.JSONArray a = new org.json.JSONArray(json == null || json.isEmpty() ? "[]" : json);
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                ArrayList<Uri> us = new ArrayList<>();
                ClipData cd = null;
                boolean allImg = true;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String d = o.optString("d", "");
                    int c = d.indexOf(',');
                    if (d.startsWith("data:") && c > 0) d = d.substring(c + 1);
                    byte[] data = Base64.decode(d, Base64.DEFAULT);
                    String m = o.optString("m", "");
                    if (!m.startsWith("image/")) allImg = false;
                    String n = o.optString("name", "").replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                    if (n.isEmpty()) n = "file" + (i + 1);
                    File f = new File(dir, (i + 1) + "_" + n);
                    FileOutputStream w = new FileOutputStream(f);
                    w.write(data);
                    w.close();
                    Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                    us.add(u);
                    if (cd == null) cd = ClipData.newRawUri("", u); else cd.addItem(new ClipData.Item(u));
                }
                String t = text == null ? "" : text;
                if (us.isEmpty() && t.isEmpty()) return "fail:empty";
                Intent it;
                if (us.size() > 1) {
                    it = new Intent(Intent.ACTION_SEND_MULTIPLE);
                    it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
                } else {
                    it = new Intent(Intent.ACTION_SEND);
                    if (us.size() == 1) it.putExtra(Intent.EXTRA_STREAM, us.get(0));
                }
                it.setType(us.isEmpty() ? "text/plain" : (allImg ? "image/*" : "*/*"));
                if (!t.isEmpty()) it.putExtra(Intent.EXTRA_TEXT, t);
                if (cd != null) it.setClipData(cd);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                String pkg = "line".equals(target) ? "jp.naver.line.android" : "fb".equals(target) ? "com.facebook.katana" : null;
                if (pkg != null) {
                    it.setPackage(pkg);
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(it); } catch (android.content.ActivityNotFoundException e) { return "fail:noapp"; }
                    return "ok";
                }
                Intent ch = Intent.createChooser(it, "分享");
                ch.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(ch));
                return "ok";
            } catch (Exception e) {
                return "fail:" + e.getMessage();
            }
        }

        @JavascriptInterface
        public String shareFiles(String json) {
            try {
                org.json.JSONArray a = new org.json.JSONArray(json);
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                ArrayList<Uri> us = new ArrayList<>();
                ClipData cd = null;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String d = o.optString("d", "");
                    int c = d.indexOf(',');
                    if (d.startsWith("data:") && c > 0) d = d.substring(c + 1);
                    byte[] data = Base64.decode(d, Base64.DEFAULT);
                    String n = o.optString("name", "").replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                    if (n.isEmpty()) n = "photo" + (i + 1) + ".jpg";
                    File f = new File(dir, (i + 1) + "_" + n);
                    FileOutputStream w = new FileOutputStream(f);
                    w.write(data);
                    w.close();
                    Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                    us.add(u);
                    if (cd == null) cd = ClipData.newRawUri("", u); else cd.addItem(new ClipData.Item(u));
                }
                if (us.isEmpty()) return "fail:empty";
                Intent it = new Intent(Intent.ACTION_SEND_MULTIPLE);
                it.setType("image/*");
                it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
                it.setClipData(cd);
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
