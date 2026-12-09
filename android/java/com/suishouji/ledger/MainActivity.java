package com.suishouji.ledger;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * 外壳：把打包在 assets 里的记账页面跑起来，并把监听服务抓到的交易注入进去。
 * 不申请 INTERNET 权限。
 */
public class MainActivity extends Activity {

    private WebView web;
    private boolean pageReady = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setSupportZoom(false);
        s.setLoadWithOverviewMode(false);
        s.setUseWideViewPort(false);
        web.setBackgroundColor(0xFFF1F3F8);
        web.addJavascriptInterface(new Bridge(), "AndroidUI");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                flush();
            }
        });
        setContentView(web);
        loadApp();
    }

    /** 用 https://suishouji.local/ 作为基地址加载，本地存储才会稳定可用；失败再退回 file:// */
    private void loadApp() {
        try {
            java.io.InputStream is = getAssets().open("index.html");
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            String html = new String(bos.toByteArray(), "UTF-8");
            web.loadDataWithBaseURL("https://suishouji.local/", html, "text/html", "UTF-8", null);
        } catch (Throwable e) {
            web.loadUrl("file:///android_asset/index.html");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        flush();
        autoRebind();
    }

    /** 权限开着但监听没心跳时主动重连（更新 App 后系统常常不自动重绑） */
    private void autoRebind() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            if (flat == null || !flat.contains(getPackageName())) return;
            long beat = PendingStore.lastBeat(this);
            if (beat > 0 && System.currentTimeMillis() - beat < 3 * 60000) return;
            android.service.notification.NotificationListenerService.requestRebind(
                    new android.content.ComponentName(this, PayListener.class));
        } catch (Throwable ignored) {
        }
    }

    /** 把队列里的交易交给页面；页面确认收下（返回 >=0）才清空队列 */
    private void flush() {
        if (!pageReady || web == null) return;
        final String pending = PendingStore.peek(this);
        if (pending == null || pending.equals("[]")) return;
        web.postDelayed(new Runnable() {
            @Override
            public void run() {
                String js = "window.__injectTx ? window.__injectTx(" + pending + ") : -1";
                web.evaluateJavascript(js, new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String v) {
                        if (v != null && !"null".equals(v) && !"-1".equals(v)) {
                            PendingStore.clear(MainActivity.this);
                        }
                    }
                });
            }
        }, 300);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    public class Bridge {
        @JavascriptInterface
        public boolean enabled() {
            try {
                String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
                return flat != null && flat.contains(getPackageName());
            } catch (Throwable e) {
                return false;
            }
        }

        @JavascriptInterface
        public void openSettings() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public String status() {
            org.json.JSONObject o = new org.json.JSONObject();
            try {
                String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
                o.put("enabled", flat != null && flat.contains(getPackageName()));
                o.put("beat", PendingStore.lastBeat(MainActivity.this));
                o.put("pending", new org.json.JSONArray(PendingStore.peek(MainActivity.this)).length());
                o.put("logCount", new org.json.JSONArray(PendingStore.logJson(MainActivity.this)).length());
            } catch (Throwable e) {
            }
            return o.toString();
        }

        @JavascriptInterface
        public void rebind() {
            try {
                android.service.notification.NotificationListenerService.requestRebind(
                        new android.content.ComponentName(MainActivity.this, PayListener.class));
            } catch (Throwable e) {
            }
        }

        @JavascriptInterface
        public String log() {
            return PendingStore.logJson(MainActivity.this);
        }

        @JavascriptInterface
        public int pending() {
            try {
                return new org.json.JSONArray(PendingStore.peek(MainActivity.this)).length();
            } catch (Throwable e) {
                return 0;
            }
        }
    }
}
