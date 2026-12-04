package dev.local.linkchoice;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final String SAMPLE = "www.example.com";
    private boolean dark;
    private int ink, muted, paper, accent;

    @Override protected void onCreate(Bundle state) {
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        ink = dark ? 0xFFF0F6F2 : 0xFF132B25;
        muted = dark ? 0xFFADBCB5 : 0xFF51665D;
        paper = dark ? 0xFF202E2A : 0xFFFFFFFF;
        accent = dark ? 0xFFABE9CE : 0xFF11654F;
        int canvas = dark ? 0xFF131C19 : 0xFFF3F6F2;
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(canvas);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout page = column();
        page.setPadding(dp(22), dp(32), dp(22), dp(28));
        FrameLayout wrap = new FrameLayout(this);
        int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(600));
        wrap.addView(page, new FrameLayout.LayoutParams(width, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(wrap);
        setContentView(scroll);

        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(getApplicationInfo().icon);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        brand.addView(icon, dp(32), dp(32));
        TextView name = text("LinkChoice", 17, ink, true);
        name.setPadding(dp(9), 0, 0, 0);
        brand.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            brand.addView(text("v" + version, 13, muted, false));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        page.addView(brand);
        add(page, text("链接打开方式", 32, ink, true), 26);
        add(page, text("点按网页链接时，选择在哪里打开。", 15, muted, false), 5);

        LinearLayout demo = card(dark ? 0xFF23443B : 0xFFDCEEE4);
        add(page, demo, 25);
        demo.addView(text("试用菜单", 20, ink, true));
        add(demo, text("轻点下方网址，体验作用域内的同款菜单。", 14, muted, false), 4);
        TextView link = text(SAMPLE, 18, accent, true);
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setPadding(dp(16), dp(12), dp(16), dp(12));
        link.setMinHeight(dp(50));
        link.setBackground(new RippleDrawable(ColorStateList.valueOf(0x301F8062), shape(paper, 15), null));
        link.setContentDescription(SAMPLE + "，试用链接菜单");
        link.setOnClickListener(this::preview);
        add(demo, link, 16);

        add(page, text("链接规则", 20, ink, true), 25);
        LinearLayout rules = card(paper);
        add(page, rules, 10);
        rule(rules, "普通网页", "点按 http、https 或 www. 开头的网页链接时显示菜单。", false);
        rule(rules, "Telegram 专属链接", "在 Telegram 内，t.me 链接继续由 Telegram 打开。", true);
        rule(rules, "微信公众号文章", "在微信内点按公众号文章，直接进入阅读页。", true);
        add(page, text("在 LSPosed 的模块作用域中勾选应用，重启对应应用后生效。", 13, muted, false), 15);
    }

    private void preview(View source) {
        Uri url = WebRoute.webUri(SAMPLE);
        int[] pos = new int[2];
        source.getLocationOnScreen(pos);
        LinkMenu.onTouchDown(this, android.os.SystemClock.uptimeMillis());
        LinkMenu.show(this, source, new Point(pos[0] + source.getWidth() / 2, pos[1] + source.getHeight()),
                url, choice -> {
                    if (choice == LinkMenu.Choice.INTERNAL) {
                        new AlertDialog.Builder(this).setTitle("内置打开预览").setMessage(url.toString()
                                + "\n\n在聊天应用里，这个选项会继续执行该应用原来的打开操作。")
                                .setPositiveButton("完成", null).show();
                    } else if (choice == LinkMenu.Choice.EXTERNAL) {
                        try { BrowserActivity.openDefault(this, url); }
                        catch (RuntimeException failed) { Toast.makeText(this, "无法启动默认浏览器", Toast.LENGTH_SHORT).show(); }
                    }
                });
    }

    private void rule(LinearLayout card, String title, String detail, boolean divide) {
        if (divide) {
            View line = new View(this);
            line.setBackgroundColor(dark ? 0xFF394640 : 0xFFDFE8E1);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
            lp.setMargins(0, dp(15), 0, dp(15));
            card.addView(line, lp);
        }
        card.addView(text(title, 16, ink, true));
        add(card, text(detail, 14, muted, false), 3);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout card(int background) {
        LinearLayout card = column();
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackground(shape(background, 22));
        return card;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private TextView text(String label, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
