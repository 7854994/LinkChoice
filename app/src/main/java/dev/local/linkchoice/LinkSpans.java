package dev.local.linkchoice;

import android.net.Uri;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

final class LinkSpans {
    private static final String QQ_NT = "com.tencent.qqnt.aio.text.style.LinkSpan";
    private static final String QQ = "com.tencent.mobileqq.text.style.LinkSpan";
    private static final String WX = "com.tencent.mm.pluginsdk.ui.span.";
    private final Set<Method> hooks = new HashSet<>();
    private final LinkHook owner;

    LinkSpans(LinkHook owner) { this.owner = owner; }

    void install(String pkg, ClassLoader loader) {
        String[] names;
        if ("com.tencent.mobileqq".equals(pkg)) {
            names = new String[] {QQ_NT, QQ, "com.tencent.android.androidbypass.span.ClickableUrlSpan",
                    "com.tencent.mobileqq.util.LoginUtil$getHtmlSpannedStr$noUnderlineUrlSpan$1"};
        } else if ("com.tencent.mm".equals(pkg)) {
            names = new String[] {WX + "z0", WX + "e0", WX + "d1", WX + "PressableClickSpan"};
        } else return;
        for (String name : names) {
            try { hook(Class.forName(name, false, loader)); }
            catch (ClassNotFoundException | LinkageError ignored) { }
        }
        XposedBridge.log("LinkChoice 1.0.0: " + pkg + " link callbacks=" + hooks.size());
    }

    // Discover the actual implementation from the tapped text on versions that rename spans.
    void watchTextClicks() {
        XposedHelpers.findAndHookMethod(TextView.class, "onTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam call) {
                MotionEvent event = (MotionEvent) call.args[0];
                if (event.getActionMasked() != MotionEvent.ACTION_DOWN) return;
                TextView view = (TextView) call.thisObject;
                CharSequence value = view.getText();
                if (!(value instanceof Spanned) || view.getLayout() == null) return;
                int index = view.getOffsetForPosition(event.getX(), event.getY());
                if (index < 0 || index > value.length()) return;
                for (ClickableSpan span : ((Spanned) value).getSpans(index, index, ClickableSpan.class)) {
                    // A plain system URLSpan already delegates to Android.
                    if (span.getClass() != URLSpan.class) hook(span.getClass());
                }
            }
        });
    }

    private void hook(Class<?> type) {
        if (!ClickableSpan.class.isAssignableFrom(type)) return;
        try {
            Method method = type.getMethod("onClick", View.class);
            if (method.getDeclaringClass() == URLSpan.class || hooks.contains(method)) return;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam call) {
                    View view = (View) call.args[0];
                    if (view == null) return;
                    Object span = call.thisObject;
                    Uri url = address(span, view);
                    if (url == null) return;
                    if (owner.chooseSpan(view, url, () -> {
                        try { XposedBridge.invokeOriginalMethod(method, span, new Object[] {view}); }
                        catch (Throwable error) { throw new IllegalStateException(error); }
                    })) call.setResult(null);
                }
            });
            hooks.add(method);
        } catch (NoSuchMethodException | RuntimeException | LinkageError ignored) { }
    }

    private static Uri address(Object span, View view) {
        if (span instanceof URLSpan) return WebRoute.webUri(((URLSpan) span).getURL());
        String type = span.getClass().getName();
        if (type.equals(QQ_NT) || type.equals(QQ)) {
            Uri url = fieldUrl(span, "d");
            if (url == null) url = fieldUrl(span, "mUrl");
            if (url != null) return url;
        }
        if (span instanceof ClickableSpan && view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text instanceof Spanned) {
                int start = ((Spanned) text).getSpanStart(span);
                int end = ((Spanned) text).getSpanEnd(span);
                if (start >= 0 && end > start) {
                    Uri url = WebRoute.webUri(text.subSequence(start, end).toString());
                    if (url != null) return url;
                }
            }
        }
        if (type.equals(WX + "e0")) return fieldUrl(span, "f");
        if (type.startsWith(WX)) {
            try {
                Object info = span.getClass().getMethod("getHrefInfo").invoke(span);
                if (info != null && info.getClass().getName().equals("gc5.n3")) {
                    return fieldUrl(info, "c");
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return null;
    }

    private static Uri fieldUrl(Object source, String name) {
        try {
            Field field = source.getClass().getDeclaredField(name);
            if (field.getType() != String.class) return null;
            field.setAccessible(true);
            return WebRoute.webUri((String) field.get(source));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }
}
