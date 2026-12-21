package il.co.all4fun.atb;

import android.net.Uri;
import android.webkit.WebView;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.getcapacitor.Plugin;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.HashSet;
import java.util.Set;

/**
 * What a page of the system tells the app about itself: that it is there to look at, and
 * whether it takes the whole screen. The page is not asked to do anything for it: small
 * scripts go into every page before anything else runs there, and report over a channel that
 * only the system's own pages have. The page has no method to call here.
 *
 * A plugin, because a plugin is loaded before the first page starts to load: the scripts must
 * be in place by then.
 */
@CapacitorPlugin(name = "ATBShell")
public class ShellPlugin extends Plugin {

    private static final String CHANNEL = "ATBShell";

    /**
     * The first page says when it is there to look at: its content is in place, its images are
     * decoded, what it brings in when it opens (a rise, a fade) has ended, and two frames have
     * been drawn since. Each of these was missing once on the iPhone, and each time the curtain
     * left a hole behind it: a blank page, a page without its logo, a page caught in the middle
     * of its entrance. It does not wait for the end of the whole load: on a slow network the
     * scripts of a page keep coming long after it is on screen.
     */
    private static final String DRAWN = """
        (function () {
          var shell = window.ATBShell;
          if (!shell) return;
          function within(ms, promise) {
            return Promise.race([promise, new Promise(function (resolve) { setTimeout(resolve, ms); })]);
          }
          function images() {
            var now = Array.prototype.filter.call(document.images, function (img) {
              return img.loading !== 'lazy';
            });
            return Promise.all(now.map(function (img) {
              return img.decode ? img.decode().catch(function () {}) : null;
            }));
          }
          function entrance() {
            var all = document.getAnimations ? document.getAnimations() : [];
            var entering = all.filter(function (a) {
              var timing = a.effect && a.effect.getComputedTiming ? a.effect.getComputedTiming() : null;
              return timing && isFinite(timing.endTime) && a.playState !== 'finished';
            });
            return Promise.all(entering.map(function (a) {
              return a.finished.catch(function () {});
            }));
          }
          function frames() {
            return new Promise(function (resolve) {
              requestAnimationFrame(function () { requestAnimationFrame(resolve); });
            });
          }
          function settle() {
            within(4000, images())
              .then(function () { return within(3000, entrance()); })
              .then(frames)
              .then(function () { shell.postMessage('drawn'); });
          }
          if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', settle, { once: true });
          } else {
            settle();
          }
        })();
        """;

    /**
     * A page says whether it takes the whole screen: `viewport-fit=cover` in its viewport, as
     * in a browser. It is told as soon as the head of the page has it, so that the edges are
     * right before the page is drawn, and again when a page changes it without a load. "Not
     * cover" waits for the whole head, which is where the answer is.
     */
    private static final String EDGES = """
        (function () {
          var shell = window.ATBShell;
          if (!shell) return;
          var known = null;
          var parsed = document.readyState !== 'loading';
          function tell() {
            var meta = document.querySelector('meta[name="viewport"]');
            var fit = meta ? (meta.getAttribute('content') || '').split(' ').join('') : '';
            var cover = fit.indexOf('viewport-fit=cover') >= 0;
            if (!cover && !parsed) return;
            if (cover === known) return;
            known = cover;
            shell.postMessage(cover ? 'cover' : 'contain');
          }
          function watch() {
            new MutationObserver(tell).observe(document.head, {
              childList: true, subtree: true, attributes: true, attributeFilter: ['content']
            });
            tell();
          }
          if (document.head) {
            watch();
          } else {
            var early = new MutationObserver(function () {
              if (!document.head) return;
              early.disconnect();
              watch();
            });
            early.observe(document.documentElement, { childList: true });
          }
          document.addEventListener('DOMContentLoaded', function () {
            parsed = true;
            tell();
          });
        })();
        """;

    /**
     * Two things a browser has and a web view does not, put back for the page under their
     * own names, so the page does not know the difference: the share sheet of the phone
     * (navigator.share, with files: the picture of the work schedule) and printing
     * (window.print). A browser that has them keeps its own.
     */
    private static final String BROWSER = """
        (function () {
          var shell = window.ATBShell;
          if (!shell) return;
          function bytes(file) {
            return new Promise(function (resolve, reject) {
              var reader = new FileReader();
              reader.onload = function () {
                var text = String(reader.result);
                resolve(text.slice(text.indexOf(',') + 1));
              };
              reader.onerror = function () { reject(reader.error); };
              reader.readAsDataURL(file);
            });
          }
          if (!navigator.share) {
            navigator.canShare = function (data) {
              return !!data && !!(data.title || data.text || data.url || (data.files && data.files.length));
            };
            navigator.share = function (data) {
              data = data || {};
              var cap = window.Capacitor || (window.top && window.top.Capacitor);
              if (!cap || !navigator.canShare(data)) return Promise.reject(new TypeError('share'));
              return Promise.all(Array.prototype.map.call(data.files || [], function (file) {
                return bytes(file).then(function (text) {
                  return { name: file.name || 'file', type: file.type || '', data: text };
                });
              })).then(function (files) {
                return cap.nativePromise('FileViewer', 'share', {
                  title: data.title || '', text: data.text || '', url: data.url || '', files: files
                });
              }).then(function () {});
            };
          }
          if (window === window.top) {
            window.print = function () { shell.postMessage('print'); };
          }
        })();
        """;

    @Override
    public void load() {
        // A web view too old for either has no reports: the curtain then goes when the load
        // ends, and every page stays inside the bars, which is what such a web view needs.
        if (
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) ||
            !(getActivity() instanceof MainActivity)
        ) {
            return;
        }
        MainActivity screen = (MainActivity) getActivity();
        WebView webView = bridge.getWebView();
        // The system itself, and the pages inside the app (the offline page).
        Set<String> pages = new HashSet<>();
        pages.add(origin(bridge.getAppUrl()));
        pages.add(bridge.getScheme() + "://" + bridge.getHost());
        try {
            WebViewCompat.addWebMessageListener(webView, CHANNEL, pages, (view, message, source, isMainFrame, reply) -> {
                String said = message.getData();
                if (!isMainFrame || said == null) return;
                switch (said) {
                    case "drawn":
                        screen.pageDrawn();
                        break;
                    case "cover":
                        screen.pageEdges(true);
                        break;
                    case "contain":
                        screen.pageEdges(false);
                        break;
                    case "print":
                        screen.printPage();
                        break;
                    default:
                        break;
                }
            });
            WebViewCompat.addDocumentStartJavaScript(webView, EDGES + DRAWN + BROWSER, pages);
        } catch (IllegalArgumentException e) {
            // An address that is not a plain origin: the same as a web view too old.
        }
    }

    private static String origin(String url) {
        Uri address = Uri.parse(url);
        return address.getScheme() + "://" + address.getAuthority();
    }
}
