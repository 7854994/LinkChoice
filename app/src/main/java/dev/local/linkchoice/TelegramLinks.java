package dev.local.linkchoice;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

final class TelegramLinks {
    // Telegram draws its chat messages itself and routes taps through this static dispatcher.
    static void install(Context host, LinkHook owner) {
        ClassLoader loader = host.getClassLoader();
        Method route = find(loader, "org.telegram.messenger.browser.Browser", "openUrl",
                "org.telegram.messenger.browser.Browser$Progress");
        if (route == null) {
            try {
                int build = host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionCode;
                if (build == 74071) route = find(loader, "jx0", "t", "ix0");
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        if (route == null) {
            XposedBridge.log("LinkChoice: Telegram dispatcher unavailable");
            return;
        }
        XposedBridge.hookMethod(route, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam call) {
                Uri original = (Uri) call.args[1];
                if (original == null || owner.recentTap() == null) return;
                Uri url = WebRoute.webUri(original.toString());
                Activity activity = call.args[0] instanceof Activity ? (Activity) call.args[0]
                        : owner.lastTouchedActivity();
                if (activity == null || activity != owner.lastTouchedActivity() || url == null
                        || WebRoute.keepInApp(WebRoute.TELEGRAM, url) || owner.continuing(url)) return;
                Object[] args = call.args.clone();
                args[1] = url;
                Method target = (Method) call.method;
                if (owner.chooseSpan(activity.getWindow().getDecorView(), url, () -> {
                    try { XposedBridge.invokeOriginalMethod(target, null, args); }
                    catch (Throwable failure) { throw new IllegalStateException(failure); }
                })) call.setResult(null);
            }
        });
        XposedBridge.log("LinkChoice: Telegram browser dispatcher installed");
    }

    private static Method find(ClassLoader loader, String type, String name, String progress) {
        try {
            Class<?> page = Class.forName(type, false, loader);
            Class<?> progressType = Class.forName(progress, false, loader);
            Method method = page.getDeclaredMethod(name, Context.class, Uri.class, boolean.class,
                    boolean.class, boolean.class, progressType, String.class,
                    boolean.class, boolean.class, boolean.class, boolean.class);
            return Modifier.isStatic(method.getModifiers()) && method.getReturnType() == void.class
                    ? method : null;
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
}
