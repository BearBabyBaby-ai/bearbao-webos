package com.bearbaby.webos;

import android.os.Bundle;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

/* 手機實體返回鍵：由 APP 本身攔下，問頁面（window.__wbBack）。
   頁面回 home＝已關掉顯示區回首頁；回 exit 或頁面沒回應才離開 APP。 */
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView w = getBridge() != null ? getBridge().getWebView() : null;
                if (w == null) { finish(); return; }
                w.evaluateJavascript(
                    "(function(){try{return window.__wbBack?window.__wbBack():'none'}catch(e){return 'none'}})()",
                    v -> {
                        if (v != null && v.contains("home")) return;
                        if (v != null && v.contains("none") && w.canGoBack()) { w.goBack(); return; }
                        finish();
                    });
            }
        });
    }
}
