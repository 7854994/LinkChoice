package dev.local.linkchoice;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.util.LinkedHashMap;
import java.util.Map;

public final class BrowserActivity extends Activity {
    static final String PACKAGE = "dev.local.linkchoice";
    static final String OPEN = PACKAGE + ".OPEN";
    static final String CANCEL = PACKAGE + ".CANCEL";

    static Intent request(String action, Uri address) {
        return new Intent(action, address).setClassName(PACKAGE, PACKAGE + ".BrowserActivity");
    }

    private static Intent view(Uri uri) {
        return new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    static Intent defaultBrowser(Context caller, Uri address) {
        Intent open = view(address);
        Intent probe = view(Uri.parse(address.getScheme() + "://browser-check.invalid/"));
        ResolveInfo app = caller.getPackageManager().resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
        if (app != null && app.activityInfo != null && app.activityInfo.exported && app.match != 0) {
            return open.setComponent(new ComponentName(app.activityInfo.packageName, app.activityInfo.name));
        }
        // Let Android resolve the browser even when the caller cannot enumerate installed apps.
        // The selector controls resolution; the browser receives the real URL in the outer intent.
        open.setSelector(probe);
        return open;
    }

    static void openDefault(Activity source, Uri address) {
        if (WebRoute.QQ.equals(source.getPackageName())) {
            // The menu choice is the user gesture. Ask Android to deliver that one browser launch.
            Intent open = defaultBrowser(source, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent selected = PendingIntent.getActivity(source, 0, open,
                    PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            try {
                selected.send();
            } catch (PendingIntent.CanceledException canceled) {
                source.startActivity(open);
            }
        } else {
            source.startActivity(defaultBrowser(source, address));
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        Uri address = WebRoute.webUri(getIntent().getDataString());
        if (!OPEN.equals(getIntent().getAction()) || address == null) {
            finish();
            return;
        }

        // Resolve a neutral hostname so that an app associated with the actual site
        // cannot displace the user's default browser.
        Intent probe = view(Uri.parse(address.getScheme() + "://browser-check.invalid/"));
        PackageManager pm = getPackageManager();
        Map<String, ResolveInfo> browsers = new LinkedHashMap<>();
        int flags = PackageManager.MATCH_DEFAULT_ONLY | PackageManager.GET_RESOLVED_FILTER;
        for (ResolveInfo r : pm.queryIntentActivities(probe, flags)) {
            if (r.activityInfo != null && r.activityInfo.exported && r.filter != null
                    && r.filter.countDataAuthorities() == 0) {
                browsers.putIfAbsent(r.activityInfo.packageName, r);
            }
        }
        ResolveInfo preferred = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
        ResolveInfo chosen = preferred == null || preferred.activityInfo == null
                ? null : browsers.get(preferred.activityInfo.packageName);
        if (chosen != null || browsers.size() == 1) {
            open(address, chosen != null ? chosen : browsers.values().iterator().next());
        } else if (browsers.isEmpty()) {
            message("未找到可用浏览器。请安装浏览器后重试，或重新点链接选择内置打开。");
        } else {
            ResolveInfo[] options = browsers.values().toArray(new ResolveInfo[0]);
            String[] names = new String[options.length];
            for (int i = 0; i < names.length; i++) names[i] = options[i].loadLabel(pm).toString();
            new AlertDialog.Builder(this).setTitle("选择浏览器")
                    .setItems(names, (dialog, i) -> open(address, options[i]))
                    .setNegativeButton("取消", (dialog, i) -> finish())
                    .setOnCancelListener(dialog -> finish()).show();
        }
    }

    private void open(Uri uri, ResolveInfo browser) {
        try {
            ComponentName target = new ComponentName(browser.activityInfo.packageName,
                    browser.activityInfo.name);
            startActivity(view(uri).setComponent(target));
            finish();
        } catch (RuntimeException failure) {
            message("浏览器未能打开。请检查系统的默认浏览器设置。");
        }
    }

    private void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        finish();
    }
}
