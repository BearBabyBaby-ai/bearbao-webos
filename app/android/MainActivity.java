package com.bearbaby.webos;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.FileProvider;
import com.getcapacitor.BridgeActivity;
import java.io.File;
import java.io.FileOutputStream;

/* 手機實體返回鍵：由 APP 本身攔下，問頁面（window.__wbBack）。
   頁面回 home＝已退回上一層；只有頁面明確回 exit（已在首頁）才離開 APP。
   一鍵複製內容轉圖片：頁面呼叫 BosNative.copyImage(PNG base64)，由 APP 放進手機剪貼簿。
   相簿分享：頁面呼叫 BosNative.shareImage(base64, 類型, 檔名)，由 APP 打開手機的分享選單，分享照片本身。 */
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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

    public class BosNative {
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
