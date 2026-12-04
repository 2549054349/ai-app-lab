package com.dsh.demo.keeper;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.webkit.JsResult;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.IOException;
import java.io.InputStream;

/**
 * 忘密本：单页 WebView 应用。
 * 页面用 https://app.local 这个本地源加载（请求被拦截并映射到 assets），
 * 这样才满足 secure context 要求，Web Crypto 的 crypto.subtle 才可用。
 */
public class MainActivity extends Activity {

    private WebView web;
    private final java.util.concurrent.atomic.AtomicInteger lastKeyboard =
            new java.util.concurrent.atomic.AtomicInteger(-1);

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 禁止截图 / 录屏，最近任务里也不显示内容
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.parseColor("#0D1016")));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setFitsSystemWindows(false);
        getWindow().setNavigationBarColor(Color.parseColor("#0D1016"));
        allowLayoutInCutout();
        hideSystemBars();

        web = new WebView(this);
        web.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.setBackgroundColor(Color.parseColor("#0d1016"));
        web.setFitsSystemWindows(false);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView v, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("知道了", (d, w) -> result.confirm())
                        .setCancelable(false)
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView v, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("确定", (d, w) -> result.confirm())
                        .setNegativeButton("取消", (d, w) -> result.cancel())
                        .setCancelable(false)
                        .show();
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                android.net.Uri u = android.net.Uri.parse(url);
                return !"app.local".equals(u.getHost());   // 只允许本地页面
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (req.getUrl() == null || !"app.local".equals(req.getUrl().getHost())) {
                    return null;
                }
                String path = req.getUrl().getPath();
                if (path == null || path.equals("/")) path = "/index.html";
                try {
                    InputStream in = getAssets().open(path.substring(1));
                    String mime = path.endsWith(".css") ? "text/css"
                            : path.endsWith(".js") ? "application/javascript"
                            : "text/html";
                    return new WebResourceResponse(mime, "utf-8", in);
                } catch (IOException e) {
                    return null;
                }
            }
        });

        // 键盘高度：API 30+ 用 IME insets（反射取值，编译目标是 API 23）
        getWindow().getDecorView().setOnApplyWindowInsetsListener((v, insets) -> {
            int ime = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    Class<?> typeCls = Class.forName("android.view.WindowInsets$Type");
                    int imeType = (int) typeCls.getMethod("ime").invoke(null);
                    Object ins = android.view.WindowInsets.class
                            .getMethod("getInsets", int.class).invoke(insets, imeType);
                    ime = ins.getClass().getField("bottom").getInt(ins);
                } catch (Throwable ignored) {
                }
            }
            if (ime != lastKeyboard.get()) {
                lastKeyboard.set(ime);
                web.evaluateJavascript("window.__setKb && window.__setKb(" + ime + ")", null);
            }
            return v.onApplyWindowInsets(insets);
        });

        web.loadUrl("https://app.local/index.html");
        setContentView(web);
    }

    /** 提供给页面调用的原生能力：写入剪贴板。 */
    public class Bridge {
        @JavascriptInterface
        public void copy(String text) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("password", text));
            }
        }
    }

    /** API 28+ 允许内容绘制到挖孔区域，用反射避免低 API 编译错误。 */
    private void allowLayoutInCutout() {
        if (Build.VERSION.SDK_INT < 28) return;
        try {
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            java.lang.reflect.Field f = lp.getClass()
                    .getField("layoutInDisplayCutoutMode");
            f.setInt(lp, 1);   // LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            getWindow().setAttributes(lp);
        } catch (Throwable ignored) {
        }
    }

    /** 沉浸式：隐藏导航键，需要时上滑临时显示。 */
    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        decor.setSystemUiVisibility(flags);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) {
            web.evaluateJavascript("window.__autoLock && window.__autoLock();", null);
        }
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            finish();
            return;
        }
        // 先问页面是否要消费返回键（关闭手势盘 / 面板）
        web.evaluateJavascript("(window.__onBack && window.__onBack()) ? '1' : '0'", value -> {
            boolean handled = "\"1\"".equals(value);
            if (handled) return;
            if (web.canGoBack()) web.goBack();
            else exitApp();
        });
    }

    private void exitApp() {
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (web != null) web.destroy();
    }
}
