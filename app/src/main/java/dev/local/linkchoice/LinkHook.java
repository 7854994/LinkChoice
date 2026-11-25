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
    private Point point;
    private final ThreadLocal<Intent> replaying = new ThreadLocal<>();
    private Uri internalUrl;
    private long internalUntil;
    private boolean resumingSpan;
    private boolean loggedMatch;

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (!app.isFirstApplication || "android".equals(app.packageName)
                || BrowserActivity.PACKAGE.equals(app.packageName)) return;
        XposedBridge.log("LinkChoice 1.0.1: loaded " + app.processName);
        LinkSpans spans = new LinkSpans(this);
        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam call) {
                Context host = (Context) call.args[0];
                spans.install(host.getPackageName(), host.getClassLoader());
            }
        });
        spans.watchTextClicks();
        XposedHelpers.findAndHookMethod(Activity.class, "dispatchTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam call) {
                        MotionEvent e = (MotionEvent) call.args[0];
                        int action = e.getActionMasked();
                        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_DOWN) {
                            if (action == MotionEvent.ACTION_DOWN) internalUrl = null;
                            Activity activity = (Activity) call.thisObject;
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
            XposedBridge.log("LinkChoice 1.0.1: menu " + route);
        }
    }

    boolean chooseSpan(View view, Uri url, Runnable internal) {
        if (resumingSpan || url == null || Looper.myLooper() != Looper.getMainLooper()) return false;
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
        boolean shown = LinkMenu.show(activity, view, anchor, choice -> {
            try {
                if (choice == LinkMenu.Choice.EXTERNAL) {
                    activity.startActivity(BrowserActivity.request(BrowserActivity.OPEN, url));
                } else if (choice == LinkMenu.Choice.INTERNAL) {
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
        if (shown) match("span");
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
                if (activity == null) return;

                try {
                    Uri url = WebRoute.read(context.getPackageName(), original);
                    if (url == null) return;
                    if (url.equals(internalUrl) && SystemClock.uptimeMillis() <= internalUntil) {
                        internalUrl = null;
                        return;
                    }
                    Point position = recentTouch && touched.get() == activity ? point : null;
                    Member method = call.method;
                    Object[] args = call.args.clone();
                    args[intentIndex] = new Intent(original);
                    if (LinkMenu.show(activity, position, choice -> {
                        boolean wantsResult = requestIndex >= 0 && (int) args[requestIndex] >= 0;
                        if (choice == LinkMenu.Choice.CANCEL && !wantsResult) return;
                        if (choice != LinkMenu.Choice.INTERNAL) {
                            boolean open = choice == LinkMenu.Choice.EXTERNAL;
                            Intent relay = BrowserActivity.request(open ? BrowserActivity.OPEN
                                    : BrowserActivity.CANCEL, open ? url : null);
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
                        call.setResult(null);
                    }
                } catch (RuntimeException ignored) {
                    // OEM windows and unparcelable host extras must leave the original call intact.
                }
            }
        };
    }
}
