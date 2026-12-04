package dev.local.linkchoice;

import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import java.util.Locale;

final class WebRoute {
    static final String WECHAT = "com.tencent.mm";
    static final String QQ = "com.tencent.mobileqq";

    static boolean wechatArticle(Uri uri) {
        if (uri == null || !"mp.weixin.qq.com".equalsIgnoreCase(uri.getHost())) return false;
        String path = uri.getPath();
        return path != null && (path.equals("/s") || path.startsWith("/s/")
                || path.equals("/mp/appmsg/show") || path.equals("/mp/appmsgalbum"));
    }

    static boolean articlePage(ComponentName target) {
        if (target == null || !WECHAT.equals(target.getPackageName())) return false;
        return target.getClassName().startsWith(WECHAT + ".plugin.brandservice.ui.timeline.preload.ui.TmplWebView");
    }
    private static final String[] URL_KEYS = {
        "rawUrl", "url", "web_url", "webUrl", "webview_url", "targetUrl", "target_url", "loadUrl"
    };

    static Uri webUri(String text) {
        if (text == null) return null;
        Uri uri = Uri.parse(text).normalizeScheme();
        String scheme = uri.getScheme();
        if (!"http".equals(scheme) && !"https".equals(scheme)) return null;
        String host = uri.getHost();
        if (host == null || host.isEmpty() || text.indexOf('\\') >= 0) return null;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) return null;
        }
        return uri;
    }

    static Uri read(String hostPackage, Intent intent) {
        ComponentName target = intent.getComponent();
        if (target == null || !hostPackage.equals(target.getPackageName()) || articlePage(target)) return null;
        String className = target.getClassName();
        String page = className.substring(className.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!(page.contains("webview") || page.contains("browser")
                || page.endsWith("webactivity") || page.endsWith("h5activity")
                || page.endsWith("webpageactivity"))) return null;

        // Read only the address used by the web page, never a share payload or referrer.
        for (String key : URL_KEYS) {
            Uri uri = webUri(intent.getStringExtra(key));
            if (uri != null) return uri;
        }
        return webUri(intent.getDataString());
    }
}
