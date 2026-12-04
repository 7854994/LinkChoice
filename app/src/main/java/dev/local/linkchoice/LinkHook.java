package dev.local.linkchoice;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.lang.reflect.Member;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class LinkHook implements IXposedHookLoadPackage {
    private WeakReference<Activity> touched = new WeakReference<>(null);
    private long touchedAt;
    private long lastDown;
    private Point point;
    private final ThreadLocal<Intent> replaying = new ThreadLocal<>();
    private Uri internalUrl;
    private long internalUntil;
    private boolean resumingSpan;
    private boolean loggedMatch;
    private QqWebWarmup qqWarmup;

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (!app.isFirstApplication || "android".equals(app.packageName)
                || BrowserActivity.PACKAGE.equals(app.packageName)) return;
        XposedBridge.log("LinkChoice 1.1.1: loaded " + app.processName);
        if (WebRoute.QQ.equals(app.packageName) && WebRoute.QQ.equals(app.processName)) qqWarmup = new QqWebWarmup();
        LinkSpans spans = new LinkSpans(this);
        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam call) {
                Context host = (Context) call.args[0];
                spans.install(host.getPackageName(), host.getClassLoader());
                if (WebRoute.TELEGRAM.equals(host.getPackageName())) TelegramLinks.install(host, LinkHook.this);
            }
        });
        spans.watchTextClicks();
        if (BrowserPage.supports(app.packageName)) new BrowserPage(app.packageName).install(this);
        XposedHelpers.findAndHookMethod(Activity.class, "dispatchTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam call) {
                        MotionEvent e = (MotionEvent) call.args[0];
                        int action = e.getActionMasked();
                        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_DOWN) {
                            Activity activity = (Activity) call.thisObject;
                            if (action == MotionEvent.ACTION_DOWN) {
                                if (WebRoute.QQ.equals(app.packageName)) BrowserPage.clearQqInternal(activity);
                                lastDown = e.getDownTime();
                                internalUrl = null;
                                LinkMenu.onTouchDown(activity, e.getDownTime());
                            }
                            touched = new WeakReference<>(activity);
                            touchedAt = e.getEventTime();
                            point = new Point((int) e.getRawX(), (int) e.getRawY());
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(Activity.class, "startActivityForResult", Intent.class,
                int.class, Bundle.class, intercept(0, 1));
        // Android's platform Fragment overload preserves its "who" routing token.
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "startActivityForResult", String.class,
                    Intent.class, int.class, Bundle.class, intercept(1, 2));
        } catch (NoSuchMethodError ignored) { }
        try {
            XposedHelpers.findAndHookMethod("android.app.ContextImpl", null, "startActivity",
                    Intent.class, Bundle.class, intercept(0, -1));
        } catch (NoSuchMethodError | XposedHelpers.ClassNotFoundError ignored) { }
    }

    private void match(String route) {
        if (!loggedMatch) {
            loggedMatch = true;
            XposedBridge.log("LinkChoice 1.1.1: menu " + route);
        }
    }

    Point recentTap() {
        return SystemClock.uptimeMillis() - touchedAt < 3500 ? point : null;
    }

    Activity lastTouchedActivity() { return touched.get(); }
    long lastDownTime() { return lastDown; }

    void afterResume(Activity activity) {
        if (qqWarmup != null) qqWarmup.afterHomeResume(activity);
    }

    boolean alreadyChoseInternal(Intent target) {
        return resumingSpan || internalUrl != null && SystemClock.uptimeMillis() <= internalUntil
                && target.getComponent() != null
                && internalUrl.equals(WebRoute.read(target.getComponent().getPackageName(), target));
    }

    boolean continuing(Uri url) {
        return resumingSpan || url.equals(internalUrl) && SystemClock.uptimeMillis() <= internalUntil;
    }

    boolean chooseSpan(View view, Uri url, Runnable internal) {
        if (resumingSpan || url == null || Looper.myLooper() != Looper.getMainLooper()) return false;
        if (WebRoute.keepInApp(view.getContext().getPackageName(), url)) return false;
        Context ctx = view.getContext();
        while (!(ctx instanceof Activity) && ctx instanceof ContextWrapper) {
            Context next = ((ContextWrapper) ctx).getBaseContext();
            if (next == null || next == ctx) break;
            ctx = next;
        }
        Activity activity = ctx instanceof Activity ? (Activity) ctx : touched.get();
        if (activity == null || !view.isAttachedToWindow()) return false;
        Point anchor = touched.get() == activity && SystemClock.uptimeMillis() - touchedAt < 3500
                ? point : null;
        boolean shown = LinkMenu.show(activity, view, anchor, url, choice -> {
            try {
                if (choice == LinkMenu.Choice.EXTERNAL) {
                    BrowserActivity.openDefault(activity, url);
                } else if (choice == LinkMenu.Choice.INTERNAL) {
                    BrowserPage.rememberQqInternal(activity);
                    internalUrl = url;
                    internalUntil = SystemClock.uptimeMillis() + 3500;
                    resumingSpan = true;
                    try { internal.run(); } finally { resumingSpan = false; }
                }
            } catch (RuntimeException error) {
                Toast.makeText(activity, "打开失败，请重新点按链接。", Toast.LENGTH_SHORT).show();
                XposedBridge.log("LinkChoice: click failed (" + error.getClass().getSimpleName() + ")");
            }
        });
        if (shown) {
            match("span");
            if (qqWarmup != null) qqWarmup.prepare(activity);
        }
        return shown;
    }

    private XC_MethodHook intercept(final int intentIndex, final int requestIndex) {
        return new XC_MethodHook(XC_MethodHook.PRIORITY_HIGHEST) {
            @Override protected void beforeHookedMethod(MethodHookParam call) {
                if (Looper.myLooper() != Looper.getMainLooper()) return;
                Intent original = (Intent) call.args[intentIndex];
                if (original == null || original == replaying.get() || resumingSpan) return;
                Context context = (Context) call.thisObject;
                boolean recentTouch = SystemClock.uptimeMillis() - touchedAt < 3500;
                Activity activity = context instanceof Activity ? (Activity) context
                        : recentTouch ? touched.get() : null;
                if (activity == null || BrowserPage.delegate(activity)) return;

                try {
                    if (WebRoute.QQ.equals(context.getPackageName())) BrowserPage.markQqLaunch(activity, original);
                    if (BrowserPage.supports(context.getPackageName()) && original.getBooleanExtra(BrowserPage.INTERNAL, false)) return;
                    Uri url = WebRoute.read(context.getPackageName(), original);
                    if (url == null || WebRoute.keepInApp(context.getPackageName(), url)) return;
                    if (url.equals(internalUrl) && SystemClock.uptimeMillis() <= internalUntil) {
                        if (BrowserPage.supports(context.getPackageName())) original.putExtra(BrowserPage.INTERNAL, true);
                        internalUrl = null;
                        return;
                    }
                    Point position = recentTouch && touched.get() == activity ? point : null;
                    Member method = call.method;
                    Object[] args = call.args.clone();
                    Intent resumed = new Intent(original);
                    String data = original.getDataString();
                    if (Intent.ACTION_VIEW.equals(original.getAction()) && data != null
                            && data.regionMatches(true, 0, "www.", 0, 4)) resumed.setDataAndType(url, original.getType());
                    args[intentIndex] = resumed;
                    if (LinkMenu.show(activity, position, url, choice -> {
                        boolean wantsResult = requestIndex >= 0 && (int) args[requestIndex] >= 0;
                        if (choice == LinkMenu.Choice.INTERNAL && BrowserPage.supports(context.getPackageName())) {
                            ((Intent) args[intentIndex]).putExtra(BrowserPage.INTERNAL, true);
                        }
                        if ((choice == LinkMenu.Choice.CANCEL || choice == LinkMenu.Choice.COPY) && !wantsResult) return;
                        if (choice == LinkMenu.Choice.COPY && wantsResult && intentIndex == 0) {
                            android.app.PendingIntent result = activity.createPendingResult((int) args[requestIndex],
                                    new Intent(), android.app.PendingIntent.FLAG_ONE_SHOT | android.app.PendingIntent.FLAG_IMMUTABLE);
                            try { if (result != null) result.send(Activity.RESULT_CANCELED); }
                            catch (android.app.PendingIntent.CanceledException ignored) { }
                            return;
                        }
                        if (choice == LinkMenu.Choice.EXTERNAL && !wantsResult && WebRoute.QQ.equals(context.getPackageName())) {
                            try { BrowserActivity.openDefault(activity, url); }
                            catch (RuntimeException failed) { Toast.makeText(activity, "无法启动默认浏览器", Toast.LENGTH_SHORT).show(); }
                            return;
                        }
                        if (choice != LinkMenu.Choice.INTERNAL) {
                            boolean open = choice == LinkMenu.Choice.EXTERNAL;
                            Intent relay = open ? BrowserActivity.defaultBrowser(context, url)
                                    : BrowserActivity.request(BrowserActivity.CANCEL, null);
                            if (!(context instanceof Activity)) relay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            args[intentIndex] = relay;
                        }
                        replaying.set((Intent) args[intentIndex]);
                        try {
                            // Resume the exact overload with its original options and result routing.
                            XposedBridge.invokeOriginalMethod(method, context, args);
                        } catch (Throwable failure) {
                            Toast.makeText(activity, "打开失败，请重新点按链接。", Toast.LENGTH_SHORT).show();
                            XposedBridge.log("LinkChoice: launch failed (" + failure.getClass().getSimpleName() + ")");
                        } finally {
                            replaying.remove();
                        }
                    })) {
                        match("activity");
                        if (qqWarmup != null) qqWarmup.prepare(activity);
                        call.setResult(null);
                    }
                } catch (RuntimeException ignored) {
                    // OEM windows and unparcelable host extras must leave the original call intact.
                }
            }
        };
    }
}
