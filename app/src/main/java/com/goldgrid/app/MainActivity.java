package com.goldgrid.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.ScriptHandler;
import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String PLATFORM_URL = "https://trader.iforex.com/webpl4/";
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    // iFOREX picks its mobile layout from the screen width, so give the page a
    // desktop-sized viewport. The automation only knows the desktop layout.
    private static final String DESKTOP_VIEWPORT_JS =
            "(function(){var m=document.querySelector('meta[name=viewport]');"
                    + "if(!m){m=document.createElement('meta');m.name='viewport';"
                    + "(document.head||document.documentElement).appendChild(m);}"
                    + "if(m.getAttribute('content')!=='width=1600'){m.setAttribute('content','width=1600');"
                    + "window.dispatchEvent(new Event('resize'));}})();";
    // Runs before the page's own scripts: hide the phone signals (touch screen,
    // small screen, mobile flag) that make iFOREX choose its mobile app.
    private static final String DESKTOP_SPOOF_JS =
            "(function(){try{"
                    + "var dp=function(o,k,v){try{Object.defineProperty(o,k,{get:function(){return v;},configurable:true});}catch(e){}};"
                    + "dp(Navigator.prototype,'maxTouchPoints',0);"
                    + "dp(Navigator.prototype,'platform','Win32');"
                    + "if(typeof NavigatorUAData!=='undefined'){dp(NavigatorUAData.prototype,'mobile',false);"
                    + "dp(NavigatorUAData.prototype,'platform','Windows');}"
                    + "dp(Screen.prototype,'width',1600);dp(Screen.prototype,'height',900);"
                    + "dp(Screen.prototype,'availWidth',1600);dp(Screen.prototype,'availHeight',860);"
                    + "['ontouchstart','ontouchend','ontouchmove','ontouchcancel'].forEach(function(k){"
                    + "try{delete Window.prototype[k];}catch(e){}try{delete window[k];}catch(e){}"
                    + "try{delete Document.prototype[k];}catch(e){}try{delete HTMLElement.prototype[k];}catch(e){}"
                    + "try{delete Element.prototype[k];}catch(e){}});"
                    + "var mm=window.matchMedia.bind(window);"
                    + "var fake=function(m,q){return {matches:m,media:q,onchange:null,addListener:function(){},"
                    + "removeListener:function(){},addEventListener:function(){},removeEventListener:function(){},"
                    + "dispatchEvent:function(){return false;}};};"
                    + "window.matchMedia=function(q){var s=String(q);"
                    + "if(/(any-)?pointer\\s*:\\s*coarse|(any-)?hover\\s*:\\s*none/.test(s))return fake(false,s);"
                    + "if(/(any-)?pointer\\s*:\\s*fine|(any-)?hover\\s*:\\s*hover/.test(s))return fake(true,s);"
                    + "return mm(q);};"
                    + "var vp=function(){var m=document.querySelector('meta[name=viewport]');"
                    + "if(m&&m.getAttribute('content')!=='width=1600')m.setAttribute('content','width=1600');};"
                    + "var mo=new MutationObserver(vp);mo.observe(document,{childList:true,subtree:true});"
                    + "window.addEventListener('load',function(){vp();setTimeout(function(){mo.disconnect();},5000);});"
                    + "}catch(e){}})();";

    private WebView web;
    private LinearLayout settingsPanel;
    private RadioButton rbDemo;
    private RadioButton rbReal;
    private RadioButton rbBreakout;
    private EditText etPerSide, etAmount, etGap, etOffset, etSl, etTp;
    private CheckBox cbDryRun, cbConfirm, cbDesktop;
    private Button btnStart, btnStop, btnToggle;
    private TextView tvStatus, tvLog;
    private ScrollView logScroll;
    private boolean running = false;
    private boolean ignoreModeChange = false;
    private ScriptHandler desktopScript;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        setupWebView();
        web.loadUrl(PLATFORM_URL);
    }

    // ------------------------------------------------------------------ UI

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private EditText numberField(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        EditText et = new EditText(this);
        et.setText(value);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setLayoutParams(new LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT));
        et.setSelectAllOnFocus(true);
        row.addView(tv);
        row.addView(et);
        parent.addView(row);
        return et;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // --- top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(6), dp(4), dp(6), dp(4));
        btnToggle = new Button(this);
        btnToggle.setText("Hide settings");
        btnStart = new Button(this);
        btnStart.setText("Start");
        btnStop = new Button(this);
        btnStop.setText("Stop");
        btnStop.setEnabled(false);
        Button btnReload = new Button(this);
        btnReload.setText("Reload");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(btnToggle, lp);
        bar.addView(btnStart, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(btnStop, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(btnReload, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        // --- status line
        tvStatus = new TextView(this);
        tvStatus.setPadding(dp(10), dp(2), dp(10), dp(2));
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(tvStatus);

        // --- settings
        ScrollView settingsScroll = new ScrollView(this);
        settingsPanel = new LinearLayout(this);
        settingsPanel.setOrientation(LinearLayout.VERTICAL);
        settingsPanel.setPadding(dp(12), dp(4), dp(12), dp(4));

        TextView accLabel = new TextView(this);
        accLabel.setText("Account");
        accLabel.setTypeface(Typeface.DEFAULT_BOLD);
        settingsPanel.addView(accLabel);
        RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.HORIZONTAL);
        rbDemo = new RadioButton(this);
        rbDemo.setText("Demo account");
        rbDemo.setId(View.generateViewId());
        rbReal = new RadioButton(this);
        rbReal.setText("Real money");
        rbReal.setId(View.generateViewId());
        rg.addView(rbDemo);
        rg.addView(rbReal);
        rbDemo.setChecked(true);
        settingsPanel.addView(rg);
        rg.setOnCheckedChangeListener((group, checkedId) -> {
            if (ignoreModeChange) return;
            if (checkedId == rbReal.getId()) confirmRealMode();
            updateStatus();
        });

        etPerSide = numberField(settingsPanel, "Orders per side (buy & sell)", "5");
        etPerSide.setInputType(InputType.TYPE_CLASS_NUMBER);
        etAmount = numberField(settingsPanel, "Amount per order (ounces)", "0.41");
        etGap = numberField(settingsPanel, "Gap between orders ($)", "5");
        etOffset = numberField(settingsPanel, "First order offset from price ($)", "5");
        etSl = numberField(settingsPanel, "Stop loss distance ($, min ~4)", "4");
        etTp = numberField(settingsPanel, "Take profit distance ($)", "5.5");

        TextView styleLabel = new TextView(this);
        styleLabel.setText("Order direction");
        styleLabel.setTypeface(Typeface.DEFAULT_BOLD);
        styleLabel.setPadding(0, dp(6), 0, 0);
        settingsPanel.addView(styleLabel);
        RadioGroup styleGroup = new RadioGroup(this);
        styleGroup.setOrientation(RadioGroup.VERTICAL);
        rbBreakout = new RadioButton(this);
        rbBreakout.setText("Buy ABOVE price (up), Sell BELOW price (down)");
        rbBreakout.setId(View.generateViewId());
        RadioButton rbRange = new RadioButton(this);
        rbRange.setText("Buy below price (down), Sell above price (up)");
        rbRange.setId(View.generateViewId());
        styleGroup.addView(rbBreakout);
        styleGroup.addView(rbRange);
        rbBreakout.setChecked(true);
        settingsPanel.addView(styleGroup);

        cbDryRun = new CheckBox(this);
        cbDryRun.setText("Dry run (fill orders but do NOT submit)");
        cbDryRun.setChecked(true);
        cbDryRun.setOnCheckedChangeListener((b, c) -> updateStatus());
        settingsPanel.addView(cbDryRun);

        cbConfirm = new CheckBox(this);
        cbConfirm.setText("Ask me before each order is submitted");
        cbConfirm.setChecked(true);
        settingsPanel.addView(cbConfirm);

        cbDesktop = new CheckBox(this);
        cbDesktop.setText("Desktop site (recommended)");
        cbDesktop.setChecked(true);
        cbDesktop.setOnCheckedChangeListener((b, c) -> {
            applyDesktopMode(c);
            web.loadUrl(PLATFORM_URL);
        });
        settingsPanel.addView(cbDesktop);

        TextView hint = new TextView(this);
        hint.setText("Log in to iFOREX below first. Buy limits go below the current price, "
                + "sell limits above. The app checks the DEMO ACCOUNT badge matches your choice.");
        hint.setTextSize(12);
        hint.setPadding(0, dp(4), 0, dp(4));
        settingsPanel.addView(hint);

        settingsScroll.addView(settingsPanel);
        root.addView(settingsScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));

        // --- log
        logScroll = new ScrollView(this);
        tvLog = new TextView(this);
        tvLog.setTextSize(11);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setPadding(dp(10), dp(2), dp(10), dp(2));
        tvLog.setBackgroundColor(Color.rgb(240, 240, 240));
        logScroll.addView(tvLog);
        root.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(80)));

        // --- web view
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        btnToggle.setOnClickListener(v -> {
            boolean show = settingsScroll.getVisibility() != View.VISIBLE;
            settingsScroll.setVisibility(show ? View.VISIBLE : View.GONE);
            btnToggle.setText(show ? "Hide settings" : "Settings");
        });
        btnStart.setOnClickListener(v -> onStartPressed());
        btnStop.setOnClickListener(v -> {
            web.evaluateJavascript("window.__gg && window.__gg.stop();", null);
            appendLog("Stop requested.");
        });
        btnReload.setOnClickListener(v -> web.loadUrl(PLATFORM_URL));
        updateStatus();
    }

    private void updateStatus() {
        String mode = rbReal.isChecked() ? "REAL MONEY" : "Demo";
        String dry = cbDryRun.isChecked() ? " | dry run (nothing submitted)" : " | LIVE submit";
        tvStatus.setText((running ? "Running — " : "Ready — ") + mode + dry);
        tvStatus.setTextColor(rbReal.isChecked() && !cbDryRun.isChecked()
                ? Color.rgb(200, 0, 0) : Color.rgb(0, 110, 0));
    }

    private void appendLog(String s) {
        tvLog.append(s + "\n");
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void setRunning(boolean r) {
        running = r;
        btnStart.setEnabled(!r);
        btnStop.setEnabled(r);
        updateStatus();
    }

    private void forceDemo() {
        ignoreModeChange = true;
        rbDemo.setChecked(true);
        ignoreModeChange = false;
        updateStatus();
    }

    private void confirmRealMode() {
        final EditText input = new EditText(this);
        input.setHint("Type REAL to confirm");
        new AlertDialog.Builder(this)
                .setTitle("Real money mode")
                .setMessage("Orders will use REAL funds in your iFOREX account. "
                        + "Losses are real and can exceed what you expect if many orders fill.\n\n"
                        + "Type REAL to enable this mode.")
                .setView(input)
                .setCancelable(false)
                .setPositiveButton("Enable", (d, w) -> {
                    if (!"REAL".equals(input.getText().toString().trim())) {
                        Toast.makeText(this, "Not confirmed — staying on Demo.", Toast.LENGTH_LONG).show();
                        forceDemo();
                    } else {
                        updateStatus();
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> forceDemo())
                .show();
    }

    // ------------------------------------------------------------------ run

    private double readNum(EditText et, String name, double min, double max) {
        double v;
        try {
            v = Double.parseDouble(et.getText().toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " is not a number.");
        }
        if (v < min || v > max) {
            throw new IllegalArgumentException(name + " must be between " + min + " and " + max + ".");
        }
        return v;
    }

    private void onStartPressed() {
        final JSONObject cfg = new JSONObject();
        final int perSide;
        final double amount, sl;
        try {
            perSide = (int) readNum(etPerSide, "Orders per side", 1, 20);
            amount = readNum(etAmount, "Amount", 0.01, 100);
            double gap = readNum(etGap, "Gap", 0.5, 500);
            double offset = readNum(etOffset, "First order offset", 1, 500);
            sl = readNum(etSl, "Stop loss", 0.5, 500);
            double tp = readNum(etTp, "Take profit", 0.5, 500);
            cfg.put("mode", rbReal.isChecked() ? "real" : "demo");
            cfg.put("perSide", perSide);
            cfg.put("amount", amount);
            cfg.put("gap", gap);
            cfg.put("firstOffset", offset);
            cfg.put("sl", sl);
            cfg.put("tp", tp);
            cfg.put("style", rbBreakout.isChecked() ? "breakout" : "range");
            cfg.put("dryRun", cbDryRun.isChecked());
            cfg.put("confirmEach", cbConfirm.isChecked());
        } catch (Exception e) {
            new AlertDialog.Builder(this).setTitle("Check settings")
                    .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
            return;
        }

        if (rbReal.isChecked() && !cbDryRun.isChecked()) {
            double maxLoss = perSide * 2 * sl * amount;
            new AlertDialog.Builder(this)
                    .setTitle("Submit REAL orders?")
                    .setMessage(String.format(Locale.US,
                            "%d buy + %d sell limit orders, %.2f oz each, will be SUBMITTED with real money.\n\n"
                                    + "If every order fills and hits its stop loss, the loss is about $%.2f "
                                    + "(plus spread).",
                            perSide, perSide, amount, maxLoss))
                    .setPositiveButton("Yes, submit", (d, w) -> startRun(cfg))
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            startRun(cfg);
        }
    }

    private void startRun(JSONObject cfg) {
        String js;
        try {
            js = readAsset("grid.js");
        } catch (Exception e) {
            appendLog("Could not load script: " + e.getMessage());
            return;
        }
        setRunning(true);
        tvLog.setText("");
        appendLog("Starting…");
        final String script = js + "\n;window.__gg.run(" + cfg.toString() + ");";
        if (cbDesktop.isChecked()) {
            web.evaluateJavascript(DESKTOP_VIEWPORT_JS, null);
            web.postDelayed(() -> web.evaluateJavascript(script, null), 1500);
        } else {
            web.evaluateJavascript(script, null);
        }
    }

    private String readAsset(String name) throws Exception {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ------------------------------------------------------------------ web view

    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        applyDesktopMode(true);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (cbDesktop.isChecked()) {
                    view.evaluateJavascript(DESKTOP_VIEWPORT_JS, null);
                    // The platform is a single-page app that can rebuild its <head>; re-apply once more.
                    view.postDelayed(() -> view.evaluateJavascript(DESKTOP_VIEWPORT_JS, null), 3000);
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "GoldGridAndroid");
    }

    /** Make the web view look like a desktop computer to iFOREX (or undo it). */
    private void applyDesktopMode(boolean desktop) {
        WebSettings s = web.getSettings();
        s.setUserAgentString(desktop ? DESKTOP_UA : null);

        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            try {
                UserAgentMetadata current = WebSettingsCompat.getUserAgentMetadata(s);
                UserAgentMetadata.Builder b = new UserAgentMetadata.Builder(current).setMobile(!desktop);
                if (desktop) b.setPlatform("Windows").setPlatformVersion("10.0.0").setModel("");
                WebSettingsCompat.setUserAgentMetadata(s, b.build());
            } catch (Exception e) {
                appendLog("Note: could not change the browser's mobile flag (" + e.getMessage() + ").");
            }
        }

        if (desktopScript != null) {
            desktopScript.remove();
            desktopScript = null;
        }
        if (desktop && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            desktopScript = WebViewCompat.addDocumentStartJavaScript(web, DESKTOP_SPOOF_JS,
                    new HashSet<>(Arrays.asList("https://*.iforex.com", "https://*.iforex.in")));
        } else if (desktop) {
            appendLog("Note: this phone's WebView is old; update 'Android System WebView' "
                    + "from the Play Store if iFOREX still shows its mobile layout.");
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    /** Called from grid.js (on a background thread). */
    private class Bridge {
        @JavascriptInterface
        public void log(String msg) {
            runOnUiThread(() -> appendLog(msg));
        }

        @JavascriptInterface
        public void done(String msg) {
            runOnUiThread(() -> {
                appendLog(msg);
                setRunning(false);
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
            });
        }

        @JavascriptInterface
        public void fail(String msg) {
            runOnUiThread(() -> {
                appendLog("STOPPED: " + msg);
                setRunning(false);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Stopped")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show();
            });
        }

        @JavascriptInterface
        public void confirmOrder(String msg) {
            runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Submit this order?")
                    .setMessage(msg)
                    .setCancelable(false)
                    .setPositiveButton("Submit", (d, w) ->
                            web.evaluateJavascript("window.__gg && window.__gg.resume(true);", null))
                    .setNegativeButton("Skip", (d, w) ->
                            web.evaluateJavascript("window.__gg && window.__gg.resume(false);", null))
                    .setNeutralButton("Stop all", (d, w) ->
                            web.evaluateJavascript("window.__gg && window.__gg.stop();", null))
                    .show());
        }
    }
}
