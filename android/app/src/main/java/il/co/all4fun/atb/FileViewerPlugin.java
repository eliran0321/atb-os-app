package il.co.all4fun.atb;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.util.Base64;
import android.webkit.MimeTypeMap;
import androidx.core.content.FileProvider;
import com.getcapacitor.JSArray;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONObject;

/**
 * A file of the system, shown on the device: an Excel export, a quote as a PDF. A web view has
 * no downloads of its own, so a tap on such a file led nowhere. The page fetches the file with
 * the session it already has and hands the bytes over; the phone opens it in the app it has
 * for that kind of file, and saving, printing and sending live there. A phone with no app for
 * the kind gets the share sheet instead, where the file can be saved or sent.
 *
 * As with the sign-in key, the plugin knows nothing about the file: it gets a name and bytes.
 * Which taps lead here is decided in the web app (native-file.ts), where it can be tested and
 * fixed without shipping a new build. The same plugin as in the iPhone app, and one thing
 * more that the iPhone has on its own: the share sheet (share).
 */
@CapacitorPlugin(name = "FileViewer")
public class FileViewerPlugin extends Plugin {

    private File folder;

    /**
     * The files of the previous run go when the app starts. Within a run they stay: an app
     * that is still reading a file must not lose it.
     */
    @Override
    public void load() {
        folder = new File(getContext().getCacheDir(), "files");
        remove(folder);
    }

    private static void remove(File file) {
        File[] inside = file.listFiles();
        if (inside != null) {
            for (File each : inside) remove(each);
        }
        // Nothing to do about a file that stays: it goes with the next clean-up of the cache.
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    @PluginMethod
    public void open(PluginCall call) {
        byte[] data;
        try {
            String text = call.getString("data");
            data = text == null ? null : Base64.decode(text, Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            data = null;
        }
        if (data == null) {
            call.reject("data", "FAILED");
            return;
        }
        String name = nameOf(call.getString("name", ""));
        Uri address;
        try {
            address = keep(name, data);
        } catch (IOException e) {
            call.reject(String.valueOf(e.getMessage()), "FAILED");
            return;
        }
        String kind = kindOf(name);
        Intent show = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(address, kind)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ArrayList<Uri> one = new ArrayList<>();
        one.add(address);
        Intent share = sheet(one, kind, "", "");
        getActivity().runOnUiThread(() -> {
            try {
                try {
                    getActivity().startActivity(show);
                } catch (ActivityNotFoundException none) {
                    getActivity().startActivity(share);
                }
                call.resolve();
            } catch (RuntimeException e) {
                call.reject(String.valueOf(e.getMessage()), "FAILED");
            }
        });
    }

    /**
     * What navigator.share is in a browser (ShellPlugin puts it in the page, because a web
     * view has none): the share sheet of the phone, with the text, the link and the files
     * that the page gave. It answers once the sheet is up: Android does not say what was
     * chosen there.
     */
    @PluginMethod
    public void share(PluginCall call) {
        ArrayList<Uri> files = new ArrayList<>();
        String kind = null;
        try {
            JSArray given = call.getArray("files", new JSArray());
            for (int i = 0; i < given.length(); i++) {
                JSONObject file = given.getJSONObject(i);
                String name = nameOf(file.optString("name"));
                files.add(keep(name, Base64.decode(file.optString("data"), Base64.DEFAULT)));
                String one = file.optString("type").isEmpty() ? kindOf(name) : file.optString("type");
                kind = kind == null || kind.equals(one) ? one : "*/*";
            }
        } catch (Exception e) {
            call.reject("files", "FAILED");
            return;
        }
        String text = call.getString("text", "");
        String link = call.getString("url", "");
        if (!link.isEmpty()) text = text.isEmpty() ? link : text + "\n" + link;
        String title = call.getString("title", "");
        if (files.isEmpty() && text.isEmpty()) {
            call.reject("nothing to share", "FAILED");
            return;
        }

        Intent share = sheet(files, kind, text, title);
        getActivity().runOnUiThread(() -> {
            try {
                getActivity().startActivity(share);
                call.resolve();
            } catch (RuntimeException e) {
                call.reject(String.valueOf(e.getMessage()), "FAILED");
            }
        });
    }

    /** The share sheet of the phone, with these files and this text. */
    private static Intent sheet(ArrayList<Uri> files, String kind, String text, String title) {
        Intent send = new Intent(files.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        send.setType(files.isEmpty() ? "text/plain" : kind);
        if (!text.isEmpty()) send.putExtra(Intent.EXTRA_TEXT, text);
        if (!title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title);
        if (files.size() == 1) send.putExtra(Intent.EXTRA_STREAM, files.get(0));
        if (files.size() > 1) send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
        if (!files.isEmpty()) {
            // The sheet shows the files, and the app that is chosen reads them, by this grant.
            ClipData clip = ClipData.newRawUri(null, files.get(0));
            for (int i = 1; i < files.size(); i++) clip.addItem(new ClipData.Item(files.get(i)));
            send.setClipData(clip);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        return Intent.createChooser(send, null);
    }

    /** A name, never a path: nothing the page sends can point outside the folder. */
    private static String nameOf(String given) {
        String name = given == null ? "" : given.replace('/', '-').replace('\\', '-');
        return name.isEmpty() || name.equals(".") || name.equals("..") ? "file" : name;
    }

    /**
     * The bytes as a file of this run of the app, and its address for another app: that app
     * gets this one file, to read, and nothing else of the app's. A folder for each file, so
     * that the name on screen is exactly the name the page gave, also when the same export
     * is opened twice.
     */
    private Uri keep(String name, byte[] data) throws IOException {
        File file = new File(new File(folder, UUID.randomUUID().toString()), name);
        File parent = file.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) throw new IOException("no room");
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
        return FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", file);
    }

    /** What kind of file it is, from the end of its name. An unknown end is just "a file". */
    private static String kindOf(String name) {
        int dot = name.lastIndexOf('.');
        String end = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String kind = MimeTypeMap.getSingleton().getMimeTypeFromExtension(end);
        return kind == null ? "application/octet-stream" : kind;
    }
}
