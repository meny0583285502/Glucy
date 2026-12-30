package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.view.Gravity;
import android.graphics.Color;

public class SukkarRemoteActivity extends Activity {
    private WebView web;
    private boolean failed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Button menu = new Button(this);
        menu.setText("☰");
        menu.setTextColor(Color.WHITE);
        menu.setBackgroundColor(Color.argb(150, 30, 41, 59));
        menu.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showMenu(); } });
        int sz = (int) (44 * getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sz, sz, Gravity.BOTTOM | Gravity.LEFT);
        lp.setMargins(12, 0, 0, 12 + sz);
        root.addView(menu, lp);
        setContentView(root);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " SukkarphoneApp/1.0");
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Bridge(), "SukkarApp");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                Uri u = Uri.parse(url);
                String host = u.getHost();
                grabPhone(u);
                if (SukkarPrefs.isOurHost(host)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (ActivityNotFoundException e) {}
                return true;
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap f) { failed = false; grabPhone(Uri.parse(url)); }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean r) { grabPhone(Uri.parse(url)); }
            @Override public void onReceivedError(WebView v, int code, String desc, String url) {
                lastErr = code + " " + desc;
                if (url != null && (url.startsWith(SukkarPrefs.BASE) || url.startsWith(SukkarPrefs.ALT))) {
                    if (url.startsWith(SukkarPrefs.BASE) && !triedAlt) {
                        triedAlt = true;
                        v.loadUrl(SukkarPrefs.ALT + url.substring(SukkarPrefs.BASE.length()));
                        return;
                    }
                    failed = true;
                    v.loadData("<html dir='rtl'><meta name='viewport' content='width=device-width'><body style='font-family:sans-serif;text-align:center;padding:40px;background:#0f172a;color:#fff'><h2>לא ניתן לפתוח את האתר</h2><p>ייתכן שאין חיבור לאינטרנט, או שהאתר חסום בסינון. בדוק ונסה שוב.</p><p dir='ltr' style='color:#94a3b8'>" + lastErr + "</p><button style='font-size:20px;padding:12px 28px' onclick='location.href=\"" + SukkarPrefs.BASE + "\"'>נסה שוב</button></body></html>", "text/html; charset=utf-8", "UTF-8");
                }
            }
        });
        web.setDownloadListener(new DownloadListener() {
            @Override public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                try {
                    DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                    String name = URLUtil.guessFileName(url, cd, mime);
                    r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                    ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                    Toast.makeText(SukkarRemoteActivity.this, "מוריד: " + name, Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e2) {}
                }
            }
        });
        if (b != null) web.restoreState(b);
        else {
            String start = SukkarPrefs.BASE + "/";
            String p = SukkarPrefs.phone(this);
            if (p.length() > 0) start = SukkarPrefs.BASE + "/view?phone=" + p;
            web.loadUrl(start);
        }
        if (SukkarPrefs.phone(this).length() > 0) SukkarAlertService.start(this);
    }

    private void showMenu() {
        final String[] items = {"דף הבית של סוכרפון", "החלפת מספר (התנתקות)", "החלפת מצב (הורים / חיישן)", "יציאה מהאפליקציה"};
        new AlertDialog.Builder(this).setTitle("סוכרפון").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                if (which == 0) web.loadUrl(SukkarPrefs.BASE + "/");
                else if (which == 1) {
                    SukkarPrefs.setPhone(SukkarRemoteActivity.this, "");
                    stopService(new Intent(SukkarRemoteActivity.this, SukkarAlertService.class));
                    web.evaluateJavascript("try{localStorage.clear();}catch(e){}", null);
                    web.loadUrl(SukkarPrefs.BASE + "/");
                } else if (which == 2) {
                    stopService(new Intent(SukkarRemoteActivity.this, SukkarAlertService.class));
                    SukkarLauncherActivity.chooseAgain(SukkarRemoteActivity.this);
                    finish();
                } else {
                    stopService(new Intent(SukkarRemoteActivity.this, SukkarAlertService.class));
                    finishAffinity();
                }
            }
        }).show();
    }

    private boolean triedAlt = false;
    private String lastErr = "";

    private void grabPhone(Uri u) {
        try {
            String host = u.getHost();
            if (!SukkarPrefs.isOurHost(host)) return;
            String p = u.getQueryParameter("phone");
            if (p == null) return;
            p = p.replaceAll("[^0-9]", "");
            if (p.length() < 7) return;
            if (!p.equals(SukkarPrefs.phone(this))) SukkarPrefs.setPhone(this, p);
            SukkarAlertService.start(this);
            askBattery();
        } catch (Exception e) {}
    }

    private void askBattery() {
        if (Build.VERSION.SDK_INT < 23 || SukkarPrefs.askedBattery(this)) return;
        SukkarPrefs.setAskedBattery(this);
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName())) return;
        } catch (Exception e) { return; }
        new AlertDialog.Builder(this)
            .setTitle("התראות ברקע")
            .setMessage("כדי לקבל התראות סוכר גם כשהמסך כבוי, יש לאשר לאפליקציה לפעול ברקע. בחלון הבא לחץ \"אפשר\".")
            .setPositiveButton("המשך", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    try {
                        startActivity(new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {}
                }
            })
            .setNegativeButton("לא עכשיו", null).show();
    }

    class Bridge {
        @JavascriptInterface public boolean isApp() { return true; }
        @JavascriptInterface public String version() { return "2.0"; }
        @JavascriptInterface public void logout() {
            SukkarPrefs.setPhone(SukkarRemoteActivity.this, "");
            stopService(new Intent(SukkarRemoteActivity.this, SukkarAlertService.class));
        }
    }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_BACK && web.canGoBack() && !failed) { web.goBack(); return true; }
        return super.onKeyDown(k, e);
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onPause() { super.onPause(); web.onPause(); }
}
