package dev.local.linkchoice;

import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import java.util.Locale;

final class WebRoute {
    static final String WECHAT = "com.tencent.mm";
    static final String QQ = "com.tencent.mobileqq";
    static final String TELEGRAM = "org.telegram.messenger";

    static boolean keepInApp(String pkg, Uri url) {
        if (WECHAT.equals(pkg)) return wechatArticle(url);
        if (!TELEGRAM.equals(pkg) || url == null || url.getHost() == null) return false;
        String host = url.getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host.equals("t.me") || host.endsWith(".t.me");
    }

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
        boolean bare = text.regionMatches(true, 0, "www.", 0, 4);
        Uri uri = Uri.parse(bare ? "https://" + text : text).normalizeScheme();
        String scheme = uri.getScheme();
        if (!"http".equals(scheme) && !"https".equals(scheme)) return null;
        String host = uri.getHost();
        if (host == null || host.isEmpty() || text.indexOf('\\') >= 0) return null;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i)) || Character.isWhitespace(text.charAt(i))
                    || Character.isSpaceChar(text.charAt(i))) return null;
        }
        if (bare) {
            String authority = uri.getEncodedAuthority();
            if (!android.util.Patterns.DOMAIN_NAME.matcher(host).matches()
                    || !host.regionMatches(true, 0, "www.", 0, 4)) return null;
            if (!authority.equalsIgnoreCase(host)) {
                if (!authority.regionMatches(true, 0, host + ":", 0, host.length() + 1)) return null;
                String port = authority.substring(host.length() + 1);
                if (!port.matches("[0-9]{1,5}") || Integer.parseInt(port) > 65535) return null;
            }
        }
        return uri;
    }

    static Uri read(String hostPackage, Intent intent) {
        ComponentName target = intent.getComponent();
        String data = intent.getDataString();
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && data != null
                && data.regionMatches(true, 0, "www.", 0, 4)) return webUri(data);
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
