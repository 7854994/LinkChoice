package dev.local.linkchoice;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

final class LinkMenu {
    // Private keyed tags on the host decor coordinate every hook, including separate class loaders.
    private static final int GESTURE_TAG = 0x6c430101;
    private static final int MENU_TAG = 0x6c430102;
    enum Choice { INTERNAL, EXTERNAL, COPY, CANCEL }
    interface Listener { void choose(Choice choice); }

    static void onTouchDown(Activity activity, long downTime) {
        if (activity.getWindow() != null) activity.getWindow().getDecorView().setTag(GESTURE_TAG, downTime);
    }

    static boolean show(Activity activity, Point touch, Uri url, Listener listener) {
        return show(activity, null, touch, url, listener);
    }

    static boolean show(Activity activity, View sender, Point touch, Uri url, Listener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
        View host = activity.getWindow().getDecorView();
        Object gesture = host.getTag(GESTURE_TAG);
        long down = gesture instanceof Long ? (Long) gesture : -1;
        Object previous = host.getTag(MENU_TAG);
        if (previous instanceof Bundle) {
            Bundle claimed = (Bundle) previous;
            // Consume the duplicate callback. Returning false would also let the original launch run.
            if (claimed.getBoolean("visible") || (down >= 0 && down == claimed.getLong("down"))) return true;
        }
        View root = sender == null ? host : sender.getRootView();
        if (!root.isAttachedToWindow() || !root.hasWindowFocus()) return false;

        Rect area = new Rect();
        root.getWindowVisibleDisplayFrame(area);
        int[] origin = new int[2];
        root.getLocationOnScreen(origin);
        if (!area.intersect(origin[0], origin[1], origin[0] + root.getWidth(), origin[1] + root.getHeight())) return false;
        int margin = dp(activity, 8);
        area.inset(margin, margin);
        if (area.isEmpty()) return false;

        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        Bundle claim = new Bundle();
        claim.putLong("down", down);
        claim.putBoolean("visible", true);
        host.setTag(MENU_TAG, claim);
        try {
            boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            int inset = dp(activity, 5);
            card.setPadding(inset, inset, inset, inset);
            addRow(card, "内置打开", Choice.INTERNAL, dark, dialog, listener);
            divider(card, dark);
            TextView browserRow = addRow(card, "默认浏览器打开", Choice.EXTERNAL, dark, dialog, listener);
            divider(card, dark);
            addRow(card, "复制链接", Choice.COPY, dark, dialog, choice -> {
                try {
                    ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
                    clipboard.setPrimaryClip(ClipData.newPlainText("链接", url.toString()));
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(activity, "链接已复制", Toast.LENGTH_SHORT).show();
                    listener.choose(choice);
                } catch (RuntimeException failed) {
                    Toast.makeText(activity, "复制失败，请重试", Toast.LENGTH_SHORT).show();
                }
            });
            browserRow.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int preferredWidth = Math.max(dp(activity, 184), browserRow.getMeasuredWidth() + inset * 2);
            card.measure(View.MeasureSpec.makeMeasureSpec(Math.min(area.width(), preferredWidth), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(area.height(), View.MeasureSpec.AT_MOST));
            int width = card.getMeasuredWidth(), height = card.getMeasuredHeight();
            int anchorX = touch == null ? area.centerX() : touch.x;
            int anchorY = touch == null ? area.centerY() : touch.y;
            int left = Math.max(area.left, Math.min(anchorX - width / 2, area.right - width));
            int top = anchorY + margin;
            if (top + height > area.bottom) top = anchorY - height - margin;
            top = Math.max(area.top, Math.min(top, area.bottom - height));

            dialog.setContentView(card);
            dialog.setCanceledOnTouchOutside(true);
            dialog.setOnCancelListener(ignored -> listener.choose(Choice.CANCEL));
            dialog.setOnDismissListener(ignored -> {
                claim.putBoolean("visible", false);
                host.postDelayed(() -> {
                    if (host.getTag(MENU_TAG) == claim) host.setTag(MENU_TAG, null);
                }, 1500);
            });
            Window window = dialog.getWindow();
            window.setTitle("LinkChoice Menu");
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            window.setFormat(PixelFormat.TRANSLUCENT);
            window.setElevation(dp(activity, 9));
            WindowManager.LayoutParams layout = window.getAttributes();
            layout.gravity = Gravity.TOP | Gravity.LEFT;
            layout.width = width;
            layout.height = height;
            // Floating dialogs use the host task's available frame as their coordinate origin.
            Rect frame = new Rect();
            root.getWindowVisibleDisplayFrame(frame);
            layout.x = left - frame.left;
            layout.y = top - frame.top;
            window.setAttributes(layout);

            WindowManager wm = activity.getWindowManager();
            boolean blur = Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled();
            GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    dark ? new int[]{0xFF45494F, 0xFF22262D} : new int[]{0xFFFFFFFF, 0xFFF0F4FA});
            glass.setCornerRadius(dp(activity, 23));
            glass.setStroke(1, dark ? 0x78FFFFFF : 0xEEFFFFFF);
            glass.setAlpha(blur ? (dark ? 205 : 194) : 248);
            window.setBackgroundDrawable(glass);
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.getDecorView().setClipToOutline(true);
            if (Build.VERSION.SDK_INT >= 31) window.setBackgroundBlurRadius(dp(activity, 23));
            dialog.show();
            return true;
        } catch (RuntimeException failure) {
            if (host.getTag(MENU_TAG) == claim) host.setTag(MENU_TAG, null);
            if (dialog.isShowing()) dialog.dismiss();
            return false;
        }
    }

    private static void divider(LinearLayout card, boolean dark) {
        View line = new View(card.getContext());
        line.setBackgroundColor(dark ? 0x29FFFFFF : 0x1D283747);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, 1);
        size.leftMargin = dp(card.getContext(), 43);
        size.rightMargin = dp(card.getContext(), 12);
        card.addView(line, size);
    }

    private static TextView addRow(LinearLayout card, String label, Choice choice, boolean dark,
            Dialog dialog, Listener listener) {
        Context ctx = card.getContext();
        int ink = dark ? 0xFFF4F5F7 : 0xFF19202B;
        TextView row = new TextView(ctx);
        row.setText(label);
        row.setTextSize(16);
        row.setTextColor(ink);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        row.setMinHeight(dp(ctx, 48));
        row.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 16), dp(ctx, 6));
        row.setCompoundDrawables(new MenuIcon(ctx, choice, ink), null, null, null);
        row.setCompoundDrawablePadding(dp(ctx, 12));
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(ctx, 17));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x35FFFFFF : 0x201B3148), null, mask));
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            listener.choose(choice);
        });
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private static int dp(Context ctx, float value) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * value);
    }

    private static final class MenuIcon extends Drawable {
        private final Choice choice;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);

        MenuIcon(Context ctx, Choice choice, int color) {
            this.choice = choice;
            pen.setColor(color);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(1.65f);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
            setBounds(0, 0, dp(ctx, 20), dp(ctx, 20));
        }

        @Override public void draw(Canvas c) {
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            if (choice == Choice.INTERNAL) {
                c.drawRoundRect(2.8f, 4, 21.2f, 20, 3.4f, 3.4f, pen);
                c.drawLine(3.5f, 9, 20.5f, 9, pen);
            } else if (choice == Choice.EXTERNAL) {
                c.drawCircle(12, 12, 9.2f, pen);
                android.graphics.Path needle = new android.graphics.Path();
                needle.moveTo(16.2f, 7.8f);
                needle.lineTo(13.3f, 13.3f);
                needle.lineTo(7.8f, 16.2f);
                needle.lineTo(10.7f, 10.7f);
                needle.close();
                c.drawPath(needle, pen);
            } else {
                c.drawRoundRect(8, 8, 20.5f, 21, 2.5f, 2.5f, pen);
                android.graphics.Path back = new android.graphics.Path();
                back.moveTo(5, 16);
                back.quadTo(3.5f, 16, 3.5f, 14);
                back.lineTo(3.5f, 5.5f);
                back.quadTo(3.5f, 3, 6, 3);
                back.lineTo(14, 3);
                back.quadTo(16, 3, 16, 5.5f);
                c.drawPath(back, pen);
            }
            c.restore();
        }

        @Override public void setAlpha(int alpha) { pen.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { pen.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
