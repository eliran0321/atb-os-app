package il.co.all4fun.atb;

import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.browser.customtabs.CustomTabColorSchemeParams;
import androidx.browser.customtabs.CustomTabsIntent;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * The sign-in page of another service, shown above the app: Google's consent screen when a
 * user connects a calendar. Google refuses to show it inside a web view, and a jump to the
 * browser app leaves the session of the system behind. The sheet is the phone's own browser
 * opened over the app (a "custom tab"), with the Google accounts that are already signed in
 * on the phone, and its answer comes back to the page that asked.
 *
 * As with the other two, the plugin knows nothing about Google or calendars: it opens an
 * address and returns the address the visit ended on. Which address, and what to do with the
 * answer, is decided in the web app (native-web-auth.ts). The same plugin as in the iPhone app.
 *
 * The answer arrives as a link of the app's own scheme (the manifest sends such links to the
 * main screen, and Capacitor hands them to every plugin). Any app can send such a link, so it
 * counts only while a sheet is open, and the web app checks what is in it (the "state" that
 * it made up itself) before it believes it.
 */
@CapacitorPlugin(name = "WebAuth")
public class WebAuthPlugin extends Plugin {

    private final Handler main = new Handler(Looper.getMainLooper());

    /** The call that waits for the sheet, and the scheme its answer comes on. */
    private PluginCall waiting;
    private String scheme;
    /** The app has been left for the sheet: its return without an answer is a closed sheet. */
    private boolean away;

    /**
     * `url`: the page to open, https only. `scheme`: the visit ends when the page is sent to
     * an address of this scheme, and that address is the answer.
     */
    @PluginMethod
    public void start(PluginCall call) {
        String text = call.getString("url");
        Uri url = text == null ? null : Uri.parse(text);
        String answerScheme = call.getString("scheme");
        if (url == null || !"https".equals(url.getScheme()) || answerScheme == null || answerScheme.isEmpty()) {
            call.reject("url", "FAILED");
            return;
        }
        getActivity().runOnUiThread(() -> {
            // One sheet at a time: a new one takes the place of the previous, which answers CANCELED.
            if (waiting != null) waiting.reject("not finished", "CANCELED");
            waiting = call;
            scheme = answerScheme;
            away = false;
            try {
                CustomTabColorSchemeParams ink = new CustomTabColorSchemeParams.Builder().setToolbarColor(MainActivity.INK).build();
                new CustomTabsIntent.Builder()
                    .setDefaultColorSchemeParams(ink)
                    .setShowTitle(true)
                    .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                    .build()
                    .launchUrl(getActivity(), url);
            } catch (RuntimeException e) {
                // No browser on the phone to show it.
                waiting = null;
                call.reject("not started", "FAILED");
            }
        });
    }

    /** The answer: a link of the awaited scheme while a sheet is open. */
    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        Uri answer = intent == null ? null : intent.getData();
        if (waiting == null || answer == null || !scheme.equalsIgnoreCase(answer.getScheme())) return;
        PluginCall call = waiting;
        waiting = null;
        call.resolve(new JSObject().put("url", answer.toString()));
    }

    @Override
    protected void handleOnPause() {
        super.handleOnPause();
        if (waiting != null) away = true;
    }

    /**
     * Back in the app. An answer reaches the app just before this, so a call that still
     * waits a moment later belongs to a sheet that was closed.
     */
    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        PluginCall call = waiting;
        if (call == null || !away) return;
        main.postDelayed(
            () -> {
                if (waiting != call) return;
                waiting = null;
                call.reject("not finished", "CANCELED");
            },
            600
        );
    }
}
