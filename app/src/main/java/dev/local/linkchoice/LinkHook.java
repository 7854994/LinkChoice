package dev.local.linkchoice;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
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

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (!app.isFirstApplication || "android".equals(app.packageName)
                || BrowserActivity.PACKAGE.equals(app.packageName)) return;
        XposedHelpers.findAndHookMethod(Activity.class, "dispatchTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam call) {
                        MotionEvent e = (MotionEvent) call.args[0];
                        int action = e.getActionMasked();
                        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_DOWN) {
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

    private XC_MethodHook intercept(final int intentIndex, final int requestIndex) {
        return new XC_MethodHook(XC_MethodHook.PRIORITY_HIGHEST) {
            @Override protected void beforeHookedMethod(MethodHookParam call) {
                if (Looper.myLooper() != Looper.getMainLooper()) return;
                Intent original = (Intent) call.args[intentIndex];
                if (original == null || original == replaying.get()) return;
                Context context = (Context) call.thisObject;
                boolean recentTouch = SystemClock.uptimeMillis() - touchedAt < 3500;
                Activity activity = context instanceof Activity ? (Activity) context
                        : recentTouch ? touched.get() : null;
                if (activity == null) return;

                try {
                    Uri url = WebRoute.read(context.getPackageName(), original);
                    if (url == null) return;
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
                    })) call.setResult(null);
                } catch (RuntimeException ignored) {
                    // OEM windows and unparcelable host extras must leave the original call intact.
                }
            }
        };
    }
}
