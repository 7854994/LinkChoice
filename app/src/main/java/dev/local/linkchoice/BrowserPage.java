package dev.local.linkchoice;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import java.util.WeakHashMap;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/** Offers a choice in a known browser window when the chat didn't expose the link before launch. */
final class BrowserPage {
    static final String INTERNAL = "dev.local.linkchoice.internal";
    private static final String X = "dev.local.linkchoice.tapX", Y = "dev.local.linkchoice.tapY";
    private final String host;
    private final WeakHashMap<Activity, Intent> scheduled = new WeakHashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private static final String DELEGATE = WebRoute.QQ + ".activity.QQBrowserDelegationActivity";
    private static final int QQ_INTERNAL_CHOICE = 0x6c430103;
    private final ThreadLocal<Intent> creatingDelegate = new ThreadLocal<>();

    BrowserPage(String host) { this.host = host; }

    static boolean supports(String pkg) { return WebRoute.QQ.equals(pkg) || WebRoute.WECHAT.equals(pkg); }

    static boolean delegate(Activity a) {
        return a != null && DELEGATE.equals(a.getComponentName().getClassName());
    }

    static void rememberQqInternal(Activity chat) {
        if (WebRoute.QQ.equals(chat.getPackageName()))
            chat.getWindow().getDecorView().setTag(QQ_INTERNAL_CHOICE, SystemClock.uptimeMillis() + 6000);
    }

    static void clearQqInternal(Activity chat) {
        if (WebRoute.QQ.equals(chat.getPackageName()))
            chat.getWindow().getDecorView().setTag(QQ_INTERNAL_CHOICE, null);
    }

    // QQ may add a scheme, wrap the address or pass it only to the destination process.
    // Bind the decision to one chat gesture and the next known QQ browser launch.
    static void markQqLaunch(Activity chat, Intent target) {
        ComponentName to = target.getComponent();
        if (chat == null || to == null || !WebRoute.QQ.equals(to.getPackageName())
                || !WebRoute.QQ.equals(chat.getPackageName())) return;
        String type = to.getClassName();
        if (!type.equals(DELEGATE) && !type.equals(WebRoute.QQ + ".activity.QQBrowserActivity")
                && !type.equals(WebRoute.QQ + ".activity.QQBrowserActivityInMain")) return;
        View root = chat.getWindow().getDecorView();
        Object expires = root.getTag(QQ_INTERNAL_CHOICE);
        if (!(expires instanceof Long)) return;
        root.setTag(QQ_INTERNAL_CHOICE, null);
        if (SystemClock.uptimeMillis() <= (Long) expires) target.putExtra(INTERNAL, true);
    }

    private boolean browser(ComponentName target) {
        if (target == null || !host.equals(target.getPackageName())) return false;
        String c = target.getClassName();
        if (WebRoute.WECHAT.equals(host)) {
            return c.equals(host + ".plugin.webview.ui.tools.MMWebViewUI")
                    || c.equals(host + ".plugin.webview.ui.tools.WebViewUI");
        }
        return c.equals(host + ".activity.QQBrowserActivity")
                || c.equals(host + ".activity.QQBrowserActivityInMain");
    }

    void install(LinkHook owner) {
        if (WebRoute.QQ.equals(host)) {
            // The delegation Activity can forward using an application context from onCreate.
            XC_MethodHook forwarding = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam call) {
                    Activity a = (Activity) call.args[0];
                    if (!delegate(a)) return;
                    Intent incoming = call.args[1] instanceof Intent ? (Intent) call.args[1] : a.getIntent();
                    creatingDelegate.set(incoming);
                }
                @Override protected void afterHookedMethod(MethodHookParam call) {
                    if (delegate((Activity) call.args[0])) creatingDelegate.remove();
                }
            };
            XposedBridge.hookAllMethods(Instrumentation.class, "callActivityOnCreate", forwarding);
            XposedBridge.hookAllMethods(Instrumentation.class, "callActivityOnNewIntent", forwarding);
        }
        XposedBridge.hookAllMethods(Instrumentation.class, "execStartActivity", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam call) {
                Activity from = null;
                Intent target = null;
                for (Object arg : call.args) {
                    if (arg instanceof Activity) from = (Activity) arg;
                    if (arg instanceof Intent) target = (Intent) arg;
                }
                if (target == null || target.getComponent() == null) return;
                ComponentName to = target.getComponent();
                if (!host.equals(to.getPackageName()) || !(browser(to) || DELEGATE.equals(to.getClassName()))) return;
                Intent forwarding = creatingDelegate.get();
                if (delegate(from) || forwarding != null) {
                    Intent prior = forwarding != null ? forwarding : from.getIntent();
                    if (prior != null) {
                        if (prior.getBooleanExtra(INTERNAL, false)) target.putExtra(INTERNAL, true);
                        if (prior.hasExtra(X)) {
                            target.putExtra(X, prior.getIntExtra(X, 0));
                            target.putExtra(Y, prior.getIntExtra(Y, 0));
                        }
                    }
                } else {
                    if (WebRoute.QQ.equals(host)) markQqLaunch(from != null ? from : owner.lastTouchedActivity(), target);
                    Point tap = owner.recentTap();
                    if (tap != null) {
                        target.putExtra(X, tap.x);
                        target.putExtra(Y, tap.y);
                    }
                    if (owner.alreadyChoseInternal(target)) target.putExtra(INTERNAL, true);
                    if (WebRoute.WECHAT.equals(host) && !target.getBooleanExtra(INTERNAL, false)
                            && tap != null && Looper.myLooper() == Looper.getMainLooper()
                            && call.args.length > 5 && Integer.valueOf(-1).equals(call.args[5])) {
                        Activity chat = from != null ? from : owner.lastTouchedActivity();
                        if (chat == null || browser(chat.getComponentName()) || chat.getWindow() == null) return;
                        Uri url = WebRoute.read(host, target);
                        if (url == null || WebRoute.wechatArticle(url)) return;
                        Intent internal = new Intent(target).putExtra(INTERNAL, true);
                        Object[] args = call.args.clone();
                        for (int i = 0; i < args.length; i++) if (args[i] == target) args[i] = internal;
                        if (owner.chooseSpan(chat.getWindow().getDecorView(), url, () -> {
                            try { XposedBridge.invokeOriginalMethod(call.method, call.thisObject, args); }
                            catch (Throwable failed) { throw new IllegalStateException(failed); }
                        })) call.setResult(null);
                    }
                }
            }
        });
        // Hook Instrumentation, which dispatches resume even when the host overrides Activity methods.
        XposedBridge.hookAllMethods(Instrumentation.class, "callActivityOnResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam call) {
                Activity a = (Activity) call.args[0];
                owner.afterResume(a);
                Intent intent = a.getIntent();
                if (!scheduled.containsKey(a)) schedule(a, intent);
            }
        });
        XposedBridge.hookAllMethods(Instrumentation.class, "callActivityOnNewIntent", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam call) {
                if (call.args.length >= 2 && call.args[0] instanceof Activity && call.args[1] instanceof Intent) {
                    schedule((Activity) call.args[0], (Intent) call.args[1]);
                }
            }
        });
    }

    private void schedule(Activity a, Intent intent) {
        if (intent == null || !browser(a.getComponentName()) || scheduled.get(a) == intent) return;
        scheduled.put(a, intent);
        if (!intent.getBooleanExtra(INTERNAL, false)) ui.post(() -> offer(a, intent, 0));
    }

    private void offer(Activity a, Intent intent, int attempt) {
        if (a.isFinishing() || a.isDestroyed() || scheduled.get(a) != intent || intent.getBooleanExtra(INTERNAL, false)) return;
        try {
            View root = a.getWindow().getDecorView();
            Uri address = WebRoute.read(host, intent);
            if (address == null && root.hasWindowFocus()) address = pageUrl(root);
            if (WebRoute.WECHAT.equals(host) && WebRoute.wechatArticle(address)) return;
            if (address != null && root.hasWindowFocus()) {
                Point tap = intent.hasExtra(X) ? new Point(intent.getIntExtra(X, 0), intent.getIntExtra(Y, 0)) : null;
                final Uri url = address;
                if (LinkMenu.show(a, tap, url, choice -> {
                    if (choice == LinkMenu.Choice.INTERNAL) return;
                    try {
                        if (choice == LinkMenu.Choice.EXTERNAL) {
                            BrowserActivity.openDefault(a, url);
                        }
                        a.finish();
                    } catch (RuntimeException e) {
                        Toast.makeText(a, "无法启动默认浏览器", Toast.LENGTH_SHORT).show();
                    }
                })) {
                    intent.putExtra(INTERNAL, true);
                    XposedBridge.log("LinkChoice 1.1.1: menu " + host + " browser");
                    return;
                }
            }
            if (attempt < 16) ui.postDelayed(() -> offer(a, intent, attempt + 1), 250);
            else XposedBridge.log("LinkChoice 1.1.1: " + host + " browser no menu focus=" + root.hasWindowFocus()
                    + " url=" + (address != null));
        } catch (RuntimeException ignored) {
            XposedBridge.log("LinkChoice 1.1.1: browser read failed " + ignored.getClass().getSimpleName());
        }
    }

    private static Uri pageUrl(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        for (Class<?> type = v.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            String name = type.getName();
            if (name.equals("android.webkit.WebView") || name.equals("com.tencent.smtt.sdk.WebView")
                    || name.equals("com.tencent.xweb.WebView") || name.equals("com.tencent.biz.pubaccount.CustomWebView")) {
                try {
                    Object url = type.getMethod("getUrl").invoke(v);
                    if (url instanceof String) return WebRoute.webUri((String) url);
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
                break;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                Uri found = pageUrl(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}
