package cool.ibukifuuko.nagisafetch;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Static product information plus a user-triggered, digest-checked update. */
public final class AboutActivity extends Activity {
    private static final String[] REPO_LINKS = {
            "https://cnb.cool/ibukifuuko/nagisafetch",
            "https://github.com/ibukifuuko-arch/nagisafetch"
    };
    private static final String CLI_LINK = "https://pypi.org/project/nagisafetch/";
    private static final String LICENCE_LINK = "https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/LICENSE";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private ThemeBook style;
    private boolean dark, busy;
    private int accent, ink, muted, surface, page, cardAlpha, strength;
    private Uri wall;
    private ThemeArt images;
    private PaneStyle pane;
    private LinearLayout content;
    private TextView versionLabel, updateStatus;
    private LinearProgressIndicator progress;
    private MaterialButton checkButton;
    private UpdateChecker.Release pending;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        // Activity#getPreferences is per subclass: read the same file the main screen writes.
        SharedPreferences prefs = getSharedPreferences("MainActivity", MODE_PRIVATE);
        if (!prefs.contains("theme") && !prefs.contains("themeId")) prefs = getPreferences(0);
        int appearance = prefs.getInt("appearance", prefs.contains("dark") ? (prefs.getBoolean("dark", false) ? 2 : 1) : 0);
        dark = appearance == 2 || (appearance == 0 && (getResources().getConfiguration().uiMode & 48) == 32);
        ThemeShelf shelf = new ThemeShelf(prefs.getAll());
        int index = shelf.resolve(prefs.getString("themeId", null), prefs.getInt("theme", 0));
        style = shelf.get(index);
        ThemeWorkshop.Draft draft = new ThemeWorkshop.Draft(index, style, prefs);
        pane = draft.pane;
        wall = draft.wall;
        strength = wall == null ? 0 : draft.strength;
        cardAlpha = pane.alpha(style, dark, strength);
        int worst = PaneStyle.worst(style, dark, strength, cardAlpha);
        accent = pane.text(style.color(dark, 0), dark, worst);
        ink = pane.text(style.ink(dark), dark, worst);
        muted = pane.text(ThemeBook.mix(ink, style.page(dark), .34f), dark, worst);
        surface = ColorUtils.setAlphaComponent(style.surface(dark), Math.round(cardAlpha * 2.55f));
        page = style.page(dark);
        images = new ThemeArt(this);
        Window window = getWindow();
        window.setStatusBarColor(page);
        window.setNavigationBarColor(page);
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(page));
        window.getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        build();
    }

    @Override protected void onDestroy() {
        if (images != null) images.close();
        io.shutdownNow();
        super.onDestroy();
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(dp(3), 1);
        if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private MaterialCardView card(LinearLayout host) {
        MaterialCardView c = new MaterialCardView(this);
        c.setCardBackgroundColor(surface);
        c.setRadius(dp(pane.radius));
        c.setCardElevation(0);
        c.setStrokeWidth(strength > 0 && pane.glass ? Math.max(1, dp(1)) : 0);
        c.setStrokeColor(dark ? 0x33ffffff : 0x2b000000);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(pane.gap);
        host.addView(c, p);
        return c;
    }

    private LinearLayout column(int pad) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        return l;
    }

    private LinearLayout row(String title, String value, View.OnClickListener action) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(13), dp(16), dp(13));
        r.setMinimumHeight(dp(52));
        r.addView(text(title, 15, ink, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = text(value, 14, muted, false);
        v.setGravity(Gravity.END);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            r.setFocusable(true);
            r.setOnClickListener(action);
        }
        return r;
    }

    private void section(LinearLayout host, String title) {
        TextView h = text(title, 13, accent, true);
        h.setPadding(dp(18), dp(20), dp(16), dp(2));
        host.addView(h);
    }

    private void link(LinearLayout host, String title, String url) {
        LinearLayout item = column(0);
        item.setPadding(dp(16), dp(13), dp(16), dp(13));
        item.setMinimumHeight(dp(52));
        item.addView(text(title, 15, ink, false));
        TextView sub = text(url.replace("https://", ""), 12, muted, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        sub.setPadding(0, dp(3), 0, 0);
        item.addView(sub);
        item.setFocusable(true);
        item.setOnClickListener(v -> open(url));
        host.addView(item);
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            Toast.makeText(this, "没有可打开链接的应用", Toast.LENGTH_SHORT).show();
        }
    }

    private void build() {
        LinearLayout root = column(0);
        root.setBackgroundColor(page);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = column(18);
        if (wall != null && strength > 0) root.setBackground(images.new Backdrop(style, dark, wall, strength));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        MaterialButton back = new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle);
        back.setText("‹");
        back.setTextSize(24);
        back.setMinWidth(0);
        back.setMinimumWidth(0);
        back.setInsetTop(0);
        back.setInsetBottom(0);
        back.setTextColor(accent);
        back.setContentDescription("返回");
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = text("关于", 22, ink, true);
        title.setPadding(dp(4), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(4);
        content.addView(header, hp);

        LinearLayout hero = new LinearLayout(this);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(18), dp(18), dp(18), dp(18));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.nf_dango);
        logo.setBackground(rounded(ColorUtils.setAlphaComponent(accent, dark ? 70 : 34), 20));
        logo.setPadding(dp(6), dp(6), dp(6), dp(6));
        hero.addView(logo, new LinearLayout.LayoutParams(dp(74), dp(74)));
        LinearLayout names = column(0);
        names.setPadding(dp(16), 0, 0, 0);
        names.addView(text("NagisaFetch", 24, ink, true));
        names.addView(text("for Android · 二次元系统信息与硬件监测", 13, muted, false));
        versionLabel = text("", 13, accent, false);
        versionLabel.setPadding(0, dp(5), 0, 0);
        names.addView(versionLabel);
        hero.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialCardView heroCard = card(content);
        heroCard.addView(hero);

        section(content, "更新");
        MaterialCardView update = card(content);
        LinearLayout box = column(16);
        update.addView(box);
        updateStatus = text("仅在点击下面按钮时访问 CNB 检查版本。", 13, muted, false);
        box.addView(updateStatus);
        progress = new LinearProgressIndicator(this);
        progress.setTrackThickness(dp(6));
        progress.setTrackCornerRadius(dp(3));
        progress.setIndicatorColor(accent);
        progress.setTrackColor(ColorUtils.setAlphaComponent(accent, 40));
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        box.addView(progress, new LinearLayout.LayoutParams(-1, dp(6)));
        checkButton = new MaterialButton(this);
        checkButton.setText("检查更新");
        checkButton.setAllCaps(false);
        checkButton.setTextColor(dark ? 0xff101217 : Color.WHITE);
        checkButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        checkButton.setCornerRadius(dp(22));
        checkButton.setOnClickListener(v -> onUpdateButton());
        box.addView(checkButton, new LinearLayout.LayoutParams(-1, dp(48)));

        section(content, "产品");
        MaterialCardView product = card(content);
        LinearLayout list = column(0);
        list.setPadding(0, dp(4), 0, dp(4));
        product.addView(list);
        list.addView(row("开发者", "伊吹风子", null));
        list.addView(row("命令行版", "nagisafetch · Python", v -> open(CLI_LINK)));
        list.addView(row("系统要求", "Android 8.0 及以上", null));
        list.addView(row("应用标识", "cool.ibukifuuko.nagisafetch", null));

        section(content, "链接");
        MaterialCardView links = card(content);
        LinearLayout linkBox = column(0);
        linkBox.setPadding(0, dp(4), 0, dp(4));
        links.addView(linkBox);
        link(linkBox, "CNB 仓库（国内源）", REPO_LINKS[0]);
        link(linkBox, "GitHub 仓库", REPO_LINKS[1]);
        link(linkBox, "MIT 许可证", LICENCE_LINK);

        section(content, "素材与隐私");
        MaterialCardView notes = card(content);
        LinearLayout noteBox = column(16);
        notes.addView(noteBox);
        noteBox.addView(text("发行包不包含角色立绘与台词。看板娘、背景和字标由用户从本机选择，图片只留在设备上，不上传服务器。", 14, ink, false));
        noteBox.addView(text("《CLANNAD》及其角色归 Key / VisualArts 所有，本项目与其无关联。硬件信息在本机读取；Root 与 Shizuku 采样需要用户主动授权，只执行固定的只读查询。", 14, muted, false));

        TextView foot = text("用 ❤ 和一点坏想法做成", 12, muted, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(22), 0, dp(10));
        content.addView(foot);

        loadVersion();
    }

    private void loadVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            versionLabel.setText("版本 " + info.versionName + "（" + info.getLongVersionCode() + "）");
        } catch (Exception e) {
            versionLabel.setText("版本信息不可用");
        }
    }

    private long versionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
        } catch (Exception e) {
            return 0;
        }
    }

    private void onUpdateButton() {
        if (busy) return;
        if (pending != null) {
            startInstall(pending);
            return;
        }
        check();
    }

    private void check() {
        busy = true;
        checkButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        updateStatus.setText("正在连接 CNB 检查版本…");
        final long installed = versionCode();
        io.execute(() -> {
            try {
                UpdateChecker.Release release = UpdateChecker.fetch();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    checkButton.setEnabled(true);
                    progress.setVisibility(View.GONE);
                    if (release.newerThan((int) installed)) {
                        pending = release;
                        String notes = release.notes.isEmpty() ? "" : "\n" + release.notes;
                        updateStatus.setText("发现 " + release.name + "（" + String.format(Locale.US, "%.1f", release.size / 1048576d) + " MiB）" + notes);
                        checkButton.setText("下载并安装");
                    } else {
                        pending = null;
                        updateStatus.setText("已是最新版本 · " + release.name);
                        checkButton.setText("再次检查");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    checkButton.setEnabled(true);
                    progress.setVisibility(View.GONE);
                    String reason = e.getMessage() == null ? "检查失败，请稍后再试" : e.getMessage();
                    updateStatus.setText(reason);
                    checkButton.setText("重试");
                });
            }
        });
    }

    private void startInstall(UpdateChecker.Release release) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            updateStatus.setText("需要允许本应用安装未知来源的应用，返回后再点一次。");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "请到系统设置中允许安装未知应用", Toast.LENGTH_LONG).show();
            }
            return;
        }
        busy = true;
        checkButton.setEnabled(false);
        progress.setIndeterminate(false);
        progress.setVisibility(View.VISIBLE);
        updateStatus.setText("正在下载 " + release.name + "…");
        final File dir = new File(getCacheDir(), "updates");
        io.execute(() -> {
            try {
                File apk = UpdateChecker.download(release, dir, (done, total) -> runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || total <= 0) return;
                    progress.setProgressCompat((int) Math.min(100, done * 100 / total), true);
                    updateStatus.setText("正在下载 " + String.format(Locale.US, "%.1f / %.1f MiB", done / 1048576d, total / 1048576d));
                }));
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    checkButton.setEnabled(true);
                    progress.setVisibility(View.GONE);
                    updateStatus.setText("校验通过，交给系统安装器。");
                    install(apk);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    checkButton.setEnabled(true);
                    progress.setVisibility(View.GONE);
                    updateStatus.setText(e.getMessage() == null ? "下载失败，请稍后再试" : e.getMessage());
                    checkButton.setText("重试");
                });
            }
        });
    }

    private void install(File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".updates", apk);
            Intent it = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(it);
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            updateStatus.setText("没有可用的安装器，请手动安装下载好的 APK。");
        }
    }
}
