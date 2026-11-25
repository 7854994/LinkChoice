package dev.local.linkchoice;

import android.app.Activity;
import android.graphics.Point;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.PopupMenu;

final class LinkMenu {
    enum Choice { INTERNAL, EXTERNAL, CANCEL }
    interface Listener { void choose(Choice choice); }

    static boolean show(Activity activity, Point touch, Listener listener) {
        return show(activity, null, touch, listener);
    }

    static boolean show(Activity activity, View sender, Point touch, Listener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
        View decor = sender == null ? activity.getWindow().getDecorView() : sender.getRootView();
        if (!(decor instanceof FrameLayout) || !decor.isAttachedToWindow()
                || !decor.hasWindowFocus()) return false;

        FrameLayout frame = (FrameLayout) decor;
        Rect visible = new Rect();
        frame.getWindowVisibleDisplayFrame(visible);
        int[] origin = new int[2];
        frame.getLocationOnScreen(origin);
        int gap = Math.round(6 * frame.getResources().getDisplayMetrics().density);
        Rect bounds = new Rect(origin[0], origin[1], origin[0] + frame.getWidth(),
                origin[1] + frame.getHeight());
        if (!bounds.intersect(visible)) return false;
        int x = touch == null ? bounds.centerX() : touch.x;
        int y = touch == null ? bounds.centerY() : touch.y;
        x = Math.max(bounds.left, Math.min(x, bounds.right - 1));
        y = Math.max(bounds.top, Math.min(y + gap, bounds.bottom - 1));
        View anchor = new View(activity);
        anchor.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.LEFT);
        // Lay out immediately: the original launch is intercepted during this UI turn.
        frame.addView(anchor, layout);
        anchor.layout(0, 0, 1, 1);
        anchor.setTranslationX(x - origin[0]);
        anchor.setTranslationY(y - origin[1]);
        try {
            PopupMenu menu = new PopupMenu(activity, anchor);
            menu.getMenu().add(0, 1, 0, "内置打开");
            menu.getMenu().add(0, 2, 1, "默认浏览器打开");
            final boolean[] selected = {false};
            menu.setOnMenuItemClickListener(item -> {
                selected[0] = true;
                listener.choose(item.getItemId() == 1 ? Choice.INTERNAL : Choice.EXTERNAL);
                return true;
            });
            menu.setOnDismissListener(ignored -> {
                frame.removeView(anchor);
                if (!selected[0]) listener.choose(Choice.CANCEL);
            });
            menu.show();
            return true;
        } catch (RuntimeException failed) {
            frame.removeView(anchor);
            return false;
        }
    }
}
