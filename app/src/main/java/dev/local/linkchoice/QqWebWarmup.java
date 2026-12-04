package dev.local.linkchoice;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.List;

/** Starts QQ's browser process without passing it a URL or starting a browser activity. */
final class QqWebWarmup {
    private static final String PROCESS = WebRoute.QQ + ":tool";
    private static final ComponentName SERVICE = new ComponentName(WebRoute.QQ, WebRoute.QQ + ".webprocess.WebCoreService");
    private final Handler main = new Handler(Looper.getMainLooper());
    private long nextCheck;

    void afterHomeResume(Activity activity) {
        if (!activity.getComponentName().getClassName().equals(WebRoute.QQ + ".activity.SplashActivity")) return;
        activity.getWindow().getDecorView().postOnAnimation(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed() && activity.getWindow().getDecorView().isShown()) {
                prepare(activity);
            }
        });
    }

    void prepare(Context source) {
        long now = SystemClock.uptimeMillis();
        if (now < nextCheck) return;
        nextCheck = now + 60_000;
        Context app = source.getApplicationContext();
        try {
            ActivityManager am = app.getSystemService(ActivityManager.class);
            PowerManager power = app.getSystemService(PowerManager.class);
            if (am == null || am.isLowRamDevice() || (power != null && power.isPowerSaveMode())) return;
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(memory);
            if (memory.lowMemory) return;
            List<ActivityManager.RunningAppProcessInfo> running = am.getRunningAppProcesses();
            if (running != null) for (ActivityManager.RunningAppProcessInfo proc : running) {
                if (PROCESS.equals(proc.processName) && proc.uid == android.os.Process.myUid()) return;
            }
            if (!PROCESS.equals(app.getPackageManager().getServiceInfo(SERVICE, 0).processName)) return;
            Connection request = new Connection(app);
            if (app.bindService(new Intent().setComponent(SERVICE), request, Context.BIND_AUTO_CREATE)) {
                main.postDelayed(request, 8_000);
            } else {
                request.run();
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // Normal link handling is independent of this optional service.
        }
    }

    private final class Connection implements ServiceConnection, Runnable {
        private final Context app;
        private boolean released;

        Connection(Context app) { this.app = app; }

        @Override public void onServiceConnected(ComponentName name, IBinder service) { run(); }
        @Override public void onNullBinding(ComponentName name) { run(); }
        @Override public void onBindingDied(ComponentName name) { run(); }
        @Override public void onServiceDisconnected(ComponentName name) { run(); }

        @Override public void run() {
            if (released) return;
            released = true;
            main.removeCallbacks(this);
            try { app.unbindService(this); } catch (IllegalArgumentException ignored) { }
        }
    }
}
