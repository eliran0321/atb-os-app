package il.co.all4fun.atb;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebView;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebViewCompat;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.BridgeWebViewClient;
import com.getcapacitor.CapConfig;
import com.getcapacitor.WebViewListener;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * The only screen of the app: the Capacitor web view around the live system, plus the things
 * a browser gives for free and a bare web view does not. The Android twin of MainViewController
 * in the iPhone app (ios/App/App/SceneDelegate.swift): the same parts, under the same names.
 */
public class MainActivity extends BridgeActivity {

    /** The ink of the top bar of the system (#2a1247). */
    static final int INK = 0xFF2A1247;

    /**
     * From this version on the web view tells a page how far the bars of the phone reach
     * (env(safe-area-inset-*)). An older one says 0, so there the app keeps every page inside
     * the bars itself (https://issues.chromium.org/issues/40699457).
     */
    private static final int WEB_VIEW_WITH_SAFE_AREAS = 140;

    private final Handler main = new Handler(Looper.getMainLooper());

    // The curtain over the first seconds (LaunchCurtain), and when it goes.
    private LaunchCurtain curtain;
    private long curtainSince;

    // The edges of the screen: behind the clock, and under the page (watchEdges below). The
    // first page is the opening page, which takes the whole screen.
    private boolean pageCovers = true;
    private int webViewVersion;

    /** The page the user was on, kept for when the phone closes the app behind their back. */
    private static final String PAGE = "page";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        config = shellConfig();
        // What the page says about itself, before the first page loads (ShellPlugin).
        registerPlugin(ShellPlugin.class);
        // The sign-in key of this device, for the page to use (BiometricKeyPlugin).
        registerPlugin(BiometricKeyPlugin.class);
        // A file of the system (an Excel export, a PDF), shown by the device (FileViewerPlugin).
        registerPlugin(FileViewerPlugin.class);
        // A sign-in page of another service, in the sheet of the browser (WebAuthPlugin).
        registerPlugin(WebAuthPlugin.class);
        // After the push plugin itself, under its name: it answers when push is not set up.
        initialPlugins.add(ShellPush.class);

        super.onCreate(savedInstanceState);
        // A phone with no web view at all shows Capacitor's own notice.
        if (bridge == null) return;

        // The app draws behind the clock and behind the navigation buttons, and both are
        // clear: what shows there is the ink of the window, or a page that takes it all.
        // Only now, with the screen in place: a window that is touched while the launch theme
        // of the phone is still on gets the title bar of that theme, and keeps it.
        SystemBarStyle clear = SystemBarStyle.dark(Color.TRANSPARENT);
        EdgeToEdge.enable(this, clear, clear);

        webViewVersion = webViewVersion();
        watchEdges();
        coverLaunch();
        goBackInThePage();
        offlineOnBadCertificate();
        pushChannel();

        // The phone closed the app while it was in the background, and the user is back: the
        // page they were on, as a browser does, and not the opening page.
        String page = savedInstanceState == null ? null : savedInstanceState.getString(PAGE);
        if (page != null && !page.equals(bridge.getAppUrl()) && ours(Uri.parse(page))) bridge.getWebView().loadUrl(page);
    }

    /**
     * The group that the notifications of the system belong to (Android 8 and up): with a
     * sound, and peeking over whatever is on the screen, like a banner on the iPhone. The
     * group that the push library makes by itself only sounds. The manifest names this one
     * as the default, so the server does not name a group at all. Whoever changes it in the
     * settings of the phone keeps their choice: making a group that exists changes nothing.
     */
    private void pushChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
            getString(R.string.push_channel_id),
            getString(R.string.push_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        );
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override
    public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (bridge != null) state.putString(PAGE, bridge.getWebView().getUrl());
    }

    /**
     * Capacitor's settings for this platform, on top of capacitor.config.json. They are set
     * here and not in that file, which the iPhone app reads as well: Capacitor leaves the
     * edges of the screen alone (watchEdges does them), and the clock is white on every screen.
     *
     * A test build (never the one in the store) can be pointed at another server:
     *   adb shell am start -n il.co.all4fun.atb/.MainActivity --es atbServer http://localhost:3030
     */
    private CapConfig shellConfig() {
        try {
            JSONObject json = new JSONObject(asset("capacitor.config.json"));
            JSONObject plugins = json.optJSONObject("plugins");
            if (plugins == null) {
                plugins = new JSONObject();
                json.put("plugins", plugins);
            }
            plugins.put("SystemBars", new JSONObject().put("insetsHandling", "disable").put("style", "DARK"));

            JSONObject server = json.optJSONObject("server");
            if (server == null) {
                server = new JSONObject();
                json.put("server", server);
            }
            // Capacitor on Android glues the first page straight onto the address of the
            // server, so here the path begins with a slash ("start" in the file, as on iOS).
            String first = server.optString("appStartPath");
            if (!first.isEmpty() && !first.startsWith("/")) server.put("appStartPath", "/" + first);
            String testServer = testExtra("atbServer");
            if (testServer != null) server.put("url", testServer);

            File folder = new File(getFilesDir(), "shell");
            if (!folder.isDirectory() && !folder.mkdirs()) return null;
            try (OutputStream out = new FileOutputStream(new File(folder, "capacitor.config.json"))) {
                out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }
            return CapConfig.loadFromFile(this, folder.getPath());
        } catch (Exception e) {
            // Capacitor then reads its own file, and the app runs with its defaults.
            return null;
        }
    }

    private String asset(String name) throws Exception {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int read = in.read(part); read > 0; read = in.read(part)) text.write(part, 0, read);
            return text.toString(StandardCharsets.UTF_8.name());
        }
    }

    /** Something passed at launch to look at the app from a computer. A store build hears none. */
    private String testExtra(String name) {
        boolean testBuild = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        Intent intent = getIntent();
        return testBuild && intent != null ? intent.getStringExtra(name) : null;
    }

    private float testSeconds(String name) {
        try {
            String text = testExtra(name);
            return text == null ? 0 : Float.parseFloat(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private int webViewVersion() {
        try {
            PackageInfo info = WebViewCompat.getCurrentWebViewPackage(this);
            return info == null || info.versionName == null ? 0 : Integer.parseInt(info.versionName.split("\\.")[0]);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * Two kinds of pages. A page that declares `viewport-fit=cover` gets the whole screen, as
     * in a browser: it draws behind the clock and down to the bottom edge, and keeps its own
     * content clear of them (env(safe-area-inset-*)). Any other page stays inside the bars,
     * and what shows behind the clock and behind the navigation buttons is the ink of the
     * window. The keyboard pushes both kinds up.
     *
     * The page says which kind it is (ShellPlugin), also when it changes without a load.
     * The arithmetic is Capacitor's own (its SystemBars plugin), which decides the same thing
     * only when a page has loaded.
     */
    private void watchEdges() {
        int bars = WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout();
        ViewCompat.setOnApplyWindowInsetsListener(getWindow().getDecorView(), (view, insets) -> {
            Insets edges = insets.getInsets(bars);
            Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean typing = insets.isVisible(WindowInsetsCompat.Type.ime());
            boolean whole = pageCovers && webViewVersion >= WEB_VIEW_WITH_SAFE_AREAS;
            if (curtain != null) curtain.setSafe(whole ? edges : Insets.NONE);

            if (whole) {
                view.setPadding(0, 0, 0, typing ? keyboard.bottom : 0);
                // Only the part of the navigation bar that the keyboard does not cover is left
                // for the page to clear.
                int below = typing ? Math.max(0, edges.bottom - keyboard.bottom) : edges.bottom;
                return new WindowInsetsCompat.Builder(insets)
                    .setInsets(bars, Insets.of(edges.left, edges.top, edges.right, below))
                    .build();
            }
            view.setPadding(edges.left, edges.top, edges.right, typing ? keyboard.bottom : edges.bottom);
            // Zero and not "consumed": a web view that is told nothing keeps its last answer.
            return new WindowInsetsCompat.Builder(insets).setInsets(bars, Insets.NONE).build();
        });
    }

    /** The page says whether it takes the whole screen (ShellPlugin). */
    void pageEdges(boolean cover) {
        if (cover == pageCovers) return;
        pageCovers = cover;
        ViewCompat.requestApplyInsets(getWindow().getDecorView());
    }

    /**
     * The web view starts empty, and the first page comes over the network. Until it is on
     * screen the curtain stands in front of the web view.
     */
    private void coverLaunch() {
        curtain = new LaunchCurtain(this, testSeconds("curtainWait"));
        addContentView(curtain, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        curtainSince = SystemClock.uptimeMillis();

        // The end of the load is the second sign, for a page that did not report (pageDrawn).
        // It comes before the page is on screen, so it is only a net: a few seconds later, and
        // only if the web view is still at rest then. A failed load is followed at once by the
        // offline page, and a redirect by the next page, and each of them reports again.
        bridge.addWebViewListener(
            new WebViewListener() {
                @Override
                public void onPageLoaded(WebView webView) {
                    if (curtain == null) return;
                    main.postDelayed(
                        () -> {
                            if (webView.getProgress() == 100) liftCurtain(0);
                        },
                        4000
                    );
                }
            }
        );
        // Whatever happens to the page, the curtain does not stay for ever. But it does stay
        // through a slow network: a load that gets nowhere is given up by the web view long
        // before this, and then the offline page reports like any other.
        main.postDelayed(this::uncover, 75_000);
    }

    /**
     * The first page says that it is there to look at (ShellPlugin): its content is in place,
     * its images are decoded and what it brings in when it opens has ended.
     */
    void pageDrawn() {
        liftCurtain(100);
    }

    /** Not before the opening had time to play, also when the page is already there. */
    private void liftCurtain(long settle) {
        if (curtain == null) return;
        long least = Math.max(1000, (long) (testSeconds("curtainHold") * 1000));
        long left = least - (SystemClock.uptimeMillis() - curtainSince);
        main.postDelayed(this::uncover, Math.max(settle, left));
    }

    private void uncover() {
        if (curtain == null) return;
        curtain.lift();
        curtain = null;

        // A test build can go on to another page of the system, to look at it.
        String path = testExtra("atbOpenPath");
        if (path != null && path.startsWith("/")) {
            main.postDelayed(() -> bridge.getWebView().loadUrl(origin() + path), 1500);
        }
    }

    /** The page asks to be printed (ShellPlugin): the print screen of the phone, with the page in it. */
    void printPage() {
        WebView webView = bridge.getWebView();
        String title = webView.getTitle();
        String name = title == null || title.isEmpty() ? getString(R.string.app_name) : title;
        PrintManager printer = (PrintManager) getSystemService(PRINT_SERVICE);
        printer.print(name, webView.createPrintDocumentAdapter(name), new PrintAttributes.Builder().build());
    }

    /** Where the system is: its scheme and host, without a path. */
    private String origin() {
        Uri app = Uri.parse(bridge.getAppUrl());
        return app.getScheme() + "://" + app.getAuthority();
    }

    /** An address of the system itself, and not of anything else. */
    private boolean ours(Uri link) {
        Uri app = Uri.parse(bridge.getAppUrl());
        return link != null && app.getScheme().equals(link.getScheme()) && app.getAuthority().equals(link.getAuthority());
    }

    /**
     * There is no back button in the shell: the back button (or swipe) of the phone goes back
     * in the page, as in a browser. On the first page it does what it does in any app.
     */
    private void goBackInThePage() {
        getOnBackPressedDispatcher()
            .addCallback(
                this,
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        WebView webView = bridge.getWebView();
                        if (curtain == null && webView.canGoBack()) {
                            webView.goBack();
                            return;
                        }
                        setEnabled(false);
                        getOnBackPressedDispatcher().onBackPressed();
                        setEnabled(true);
                    }
                }
            );
    }

    /**
     * A connection whose certificate the phone does not accept is refused, as in a browser. A
     * web view then stays on an empty page and says nothing (Capacitor shows the offline page
     * only for the failures the web view reports as such), so when it is the system itself
     * that was refused, the offline page comes here. It happens on a network that stands in
     * the way of the system (a content filter, the sign-in page of a public network).
     */
    private void offlineOnBadCertificate() {
        bridge.setWebViewClient(
            new BridgeWebViewClient(bridge) {
                @Override
                public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                    handler.cancel();
                    String offline = bridge.getErrorUrl();
                    if (offline != null && ours(Uri.parse(error.getUrl()))) view.loadUrl(offline);
                }
            }
        );
    }

    /**
     * The session of whoever is signed in is a cookie, and the web view writes cookies to the
     * disk only every half a minute or so. Someone who signs in and closes the app at once
     * would be signed out the next time, so they are written whenever the app is left.
     */
    @Override
    public void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    /**
     * The app was opened, or brought back, by something outside it. Capacitor tells the
     * plugins (a tapped notification, the answer of a sign-in sheet), and a link to the
     * system itself opens here, where the session is.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (bridge == null || intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri link = intent.getData();
        // Only the system's own address: any app can send this screen a link.
        if (ours(link)) bridge.getWebView().loadUrl(link.toString());
    }
}
