package io.github.arseniiyamnii.study;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.getcapacitor.WebViewListener;
import androidx.activity.OnBackPressedCallback;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.getcapacitor.BridgeActivity;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

public class MainActivity extends BridgeActivity {
    private static final String RELOAD_JS = "(function(){try{if(typeof window.__beforeNativeReload==='function'){Promise.resolve(window.__beforeNativeReload()).catch(function(){}).then(function(){location.reload()});return 'js'}}catch(e){}location.reload();return 'reload'})()";
    private SwipeRefreshLayout refresher;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final String BACK_JS = "(function(){try{if(typeof window.onNativeBack==='function')return !!window.onNativeBack();var h=location.hash;if(h&&h!=='#'&&h!=='#/'){history.back();return true}return false}catch(e){return false}})()";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NativeHttpPlugin.class);
        registerPlugin(ContentPlugin.class);
        registerPlugin(SpeechPlugin.class);
        registerPlugin(WidgetPlugin.class);
        registerPlugin(ShellPlugin.class);
        super.onCreate(savedInstanceState);
        ShellPlugin.applyOrientation(this);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView wv = bridge.getWebView();
                wv.evaluateJavascript(BACK_JS, value -> {
                    if (!"true".equals(value)) finish();
                });
            }
        });
        setupPullToRefresh();
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(bridge.getWebView(), readAsset("tts-shim.js"), Collections.singleton("*"));
        }
    }

    private void setupPullToRefresh() {
        WebView wv = bridge.getWebView();
        ViewGroup parent = (ViewGroup) wv.getParent();
        if (parent == null) return;
        int index = parent.indexOfChild(wv);
        ViewGroup.LayoutParams lp = wv.getLayoutParams();
        parent.removeView(wv);
        refresher = new AxisRefreshLayout(this);
        refresher.addView(wv, new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        parent.addView(refresher, index, lp);
        ViewCompat.setOnApplyWindowInsetsListener(refresher, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(refresher);
        refresher.setOnChildScrollUpCallback((p, child) -> wv.getScrollY() > 0);
        refresher.setOnRefreshListener(() -> {
            wv.evaluateJavascript(RELOAD_JS, null);
            handler.postDelayed(() -> refresher.setRefreshing(false), 10000);
        });
        bridge.addWebViewListener(new WebViewListener() {
            @Override
            public void onPageLoaded(WebView webView) {
                refresher.setRefreshing(false);
            }
        });
    }

    private String readAsset(String name) {
        try (InputStream is = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return "";
        }
    }
}
