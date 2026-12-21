package il.co.all4fun.atb;

import android.Manifest;
import com.capacitorjs.plugins.pushnotifications.PushNotificationsPlugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.google.firebase.FirebaseApp;

/**
 * The push plugin, with one difference: in a build that was made without the push settings of
 * the app (google-services.json, which is not in the repository), asking for the address of
 * the device answers "not set up" instead of stopping the whole app. With the settings in
 * place it is the plugin as it is. It stands under the plugin's own name, so the page talks
 * to it without knowing.
 */
@CapacitorPlugin(
    name = "PushNotifications",
    permissions = @Permission(strings = { Manifest.permission.POST_NOTIFICATIONS }, alias = "receive")
)
public class ShellPush extends PushNotificationsPlugin {

    private boolean setUp() {
        return !FirebaseApp.getApps(getContext()).isEmpty();
    }

    @PluginMethod
    @Override
    public void register(PluginCall call) {
        if (!setUp()) {
            call.reject("push is not set up in this build", "UNAVAILABLE");
            return;
        }
        super.register(call);
    }

    @PluginMethod
    @Override
    public void unregister(PluginCall call) {
        if (!setUp()) {
            call.resolve();
            return;
        }
        super.unregister(call);
    }
}
