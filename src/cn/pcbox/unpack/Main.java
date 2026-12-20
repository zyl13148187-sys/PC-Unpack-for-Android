package cn.pcbox.unpack;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class Main extends Activity {
    static final int INK = 0xff132d35, TEAL = 0xff006957, SOFT = 0xffe1f5ed, SUB = 0xff516971,
                     PAPER = 0xffffffff, MINT = 0xff80f5c5, RED = 0xffa2322c, BG = 0xfff2f5f8;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newSingleThreadExecutor();
    SharedPreferences pref;
    File root, source, output;
    int threads;
    TextView free, chosen, sub, where, start, perm, status, stats, pct, queuePause, cancel;
    TextView browseBtn;
    LinearLayout jobs, hist, modes, qList;
    boolean histAll;
    long doneAt;
    boolean wasBusy;
    ProgressBar progress;
    String lastLog = "-", lastQueue = "-";
    /** Session-only password; never written to preferences or logs. */
    String password = "";
    TextView pwRow, installInfo;
    boolean asking, inspecting;
    XdGame preview;
    String inspectError;
    void select(File file) {
        source = file;
        preview = null;
        inspectError = null;
        inspecting = true;
        io.execute(() -> {
            try {
                XdGame info = XdGame.inspect(file, true);
                ui.post(() -> inspected(file, info, null));
            } catch (Exception e) {
                ui.post(() -> inspected(file, null, e.getMessage() == null ? "请检查安装包" : e.getMessage()));
            }
        });
    }
    void inspected(File file, XdGame info, String error) {
        if (isDestroyed() || source != file) return;
        inspecting = false;
        preview = info;
        inspectError = error;
        refresh();
    }
    int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
    GradientDrawable fill(int c, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(radius));
        return g;
    }
    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    void pad(View v, int x, int y) {
        v.setPadding(dp(x), dp(y), dp(x), dp(y));
    }
    void add(LinearLayout l, View v, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(gap);
        l.addView(v, p);
    }
    void flex(LinearLayout l, View v, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = dp(gap);
        l.addView(v, p);
    }
    TextView text(String s, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.12f);
        if (bold)
            v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    TextView click(String label, int color, int bg, View.OnClickListener f) {
        TextView v = text(label, 14, color, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(46));
        pad(v, 12, 10);
        v.setBackground(pressable(bg, 14));
        v.setOnClickListener(f);
        v.setFocusable(true);
        return v;
    }
    Drawable pressable(int bg, int radius) {
        GradientDrawable content = fill(bg, radius);
        GradientDrawable mask = fill(0xffffffff, radius);
        int ripple = isDark(bg) ? 0x40ffffff : 0x1f000000;
        return new RippleDrawable(ColorStateList.valueOf(ripple), content, mask);
    }
    boolean isDark(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return (r * 299 + g * 587 + b * 114) / 1000 < 128;
    }
    LinearLayout card() {
        LinearLayout box = col();
        pad(box, 17, 16);
        box.setBackground(fill(PAPER, 20));
        return box;
    }
    void say(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
    void copy(String s) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("PC 路径", s));
        if (Build.VERSION.SDK_INT < 33)
            say("路径已复制");
    }
    String pretty(File f) {
        return f.equals(root) ? "内部存储"
                              : f.getAbsolutePath().replace(root.getAbsolutePath() + "/", "内部存储 / ");
    }
    public void onCreate(Bundle state) {
        super.onCreate(state);
        root = Environment.getExternalStorageDirectory();
        pref = getSharedPreferences(Worker.PREF, 0);
        output = new File(pref.getString("out", new File(root, "PCGames").getPath()));
        threads = pref.getInt("thread", 6);
        if (state != null && state.containsKey("src"))
            select(new File(state.getString("src")));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = col();
        pad(page, 18, 20);
        page.setPadding(dp(18), dp(20), dp(18), dp(16));
        scroll.addView(page);
        LinearLayout shell = col();
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout dock = col();
        dock.setBackgroundColor(BG);
        dock.setPadding(dp(18), dp(10), dp(18), dp(20));
        start = click("开始解包", PAPER, TEAL, v -> start());
        start.setTextSize(17);
        start.setMinHeight(dp(54));
        dock.addView(start, new LinearLayout.LayoutParams(-1, dp(54)));
        shell.addView(dock);
        setContentView(shell);
        LinearLayout title = row();
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.box);
        title.addView(logo, dp(43), dp(43));
        LinearLayout name = col();
        name.addView(text("PC 解包大师", 22, INK, true));
        name.addView(text("PCBOX    /    ARM64", 11, TEAL, true));
        flex(title, name, 12);
        title.addView(click("说明", TEAL, PAPER, v -> about()));
        add(page, title, 0);
        free = text("", 13, SUB, false);
        add(page, free, 17);
        perm = click("授权访问文件  ›", TEAL, SOFT, v -> access());
        add(page, perm, 12);
        LinearLayout hero = col();
        pad(hero, 20, 21);
        GradientDrawable heroBg =
            new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff102e38, 0xff10524b});
        heroBg.setCornerRadius(dp(24));
        hero.setBackground(heroBg);
        add(hero, text("源文件", 12, MINT, true), 0);
        chosen = text("选择 PC 安装包", 22, PAPER, true);
        add(hero, chosen, 10);
        sub = text("", 13, 0xffd1eae5, false);
        add(hero, sub, 6);
        browseBtn = click("浏览手机文件", INK, MINT, v -> browse(false));
        add(hero, browseBtn, 19);
        add(page, hero, 14);
        LinearLayout config = card();
        add(config, text("输出位置", 12, TEAL, true), 0);
        where = text("", 15, INK, true);
        pad(where, 0, 12);
        where.setMinHeight(dp(48));
        where.setOnClickListener(v -> browse(true));
        add(config, where, 1);
        add(config, text("自动新建子目录，不覆盖同名目录，保留原包。", 12, SUB, false), 0);
        installInfo = text("", 13, TEAL, false);
        pad(installInfo, 12, 11);
        add(config, installInfo, 12);
        add(config, text("速度模式", 15, INK, true), 19);
        modes = row();
        add(config, modes, 10);
        modeButtons();
        add(config, text("高速最多 6 线程；设备发热时建议选均衡。", 12, SUB, false), 9);
        pwRow = click("加密安装包？手动输入密码", TEAL, SOFT, v -> askPassword(null));
        pad(pwRow, 12, 11);
        add(config, pwRow, 14);
        add(page, config, 13);
        jobs = card();
        add(page, jobs, 13);
        LinearLayout jr = row();
        status = text("", 15, INK, true);
        flex(jr, status, 0);
        pct = text("", 18, TEAL, true);
        jr.addView(pct);
        add(jobs, jr, 0);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(TEAL));
        progress.setMax(100);
        add(jobs, progress, 10);
        stats = text("", 13, SUB, false);
        add(jobs, stats, 7);
        LinearLayout acts = row();
        cancel = click("取消当前", RED, 0xffffeeeb, v -> {
            Extract x = Worker.active;
            if (x != null)
                new AlertDialog.Builder(this)
                    .setTitle("取消当前任务？")
                    .setMessage("原包不变，部分文件将保留在“未完成”目录。后续任务不受影响。 ")
                    .setNegativeButton("返回", null)
                    .setPositiveButton("停止", (d, w) -> x.cancel())
                    .show();
        });
        flex(acts, cancel, 0);
        queuePause = click("暂停队列", TEAL, SOFT, v -> {
            Worker.waiting = !Worker.waiting;
            if (!Worker.waiting && Worker.active == null && !Worker.queue.isEmpty())
                startForegroundService(new Intent(this, Worker.class));
            refresh();
        });
        flex(acts, queuePause, 8);
        add(jobs, acts, 13);
        qList = col();
        add(jobs, qList, 3);
        add(page, text("最近任务", 18, INK, true), 23);
        hist = col();
        add(page, hist, 0);
        add(page,
            text("支持 XDGAME 单卷和分卷绿色安装，不运行 Windows 脚本。\n请只处理可信来源的安装包。", 12, SUB, false),
            18);
    }
    void modeButtons() {
        modes.removeAllViews();
        int[] values = {4, 6, 8};
        String[] names = {"均衡", "高速", "极限"};
        for (int i = 0; i < values.length; i++) {
            int n = values[i];
            boolean yes = threads == n;
            TextView b = click(names[i],
                yes ? PAPER : SUB, yes ? TEAL : BG, v -> {
                    threads = n;
                    pref.edit().putInt("thread", n).apply();
                    modeButtons();
                });
            b.setContentDescription(names[i] + "，最多 " + n + " 线程" + (yes ? "，已选中" : ""));
            pad(b, 2, 10);
            flex(modes, b, i == 0 ? 0 : 6);
        }
    }
    public void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (source != null)
            b.putString("src", source.toString());
    }
    final Runnable ticker = new Runnable() {
        public void run() {
            refresh();
            ui.postDelayed(this, 900);
        }
    };
    public void onResume() {
        super.onResume();
        ui.removeCallbacks(ticker);
        ticker.run();
    }
    public void onPause() {
        ui.removeCallbacks(ticker);
        super.onPause();
    }
    public void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }
    void refresh() {
        boolean granted = Environment.isExternalStorageManager();
        perm.setVisibility(granted ? View.GONE : View.VISIBLE);
        free.setText(granted
                ? "内部存储  ·  可用 " + Extract.units(root.getUsableSpace()) + "     /     本地离线"
                : "离线处理  ·  不需要 Root 或网络");
        String sn = source == null ? "选择 PC 安装包" : source.getName();
        if (!sn.contentEquals(chosen.getText()))
            chosen.setText(sn);
        String browseLabel = source == null ? "浏览手机文件" : "更换文件";
        if (!browseLabel.contentEquals(browseBtn.getText()))
            browseBtn.setText(browseLabel);
        sub.setText(source == null
                ? "EXE  /  7Z  /  ZIP  /  RAR  /  ISO  /  BIN"
                : Extract.units(source.length()) + "   ·   " + pretty(source.getParentFile()));
        where.setText(pretty(output) + "   ›");
        Extract a = Worker.active;
        boolean busy = a != null || !Worker.queue.isEmpty();
        boolean install = preview != null;
        installInfo.setVisibility(install || inspectError != null ? View.VISIBLE : View.GONE);
        if (install) {
            installInfo.setTextColor(TEAL);
            installInfo.setBackground(fill(SOFT, 14));
            installInfo.setText("XDGAME  ·  绿色安装  ·  " + preview.parts.size() + " 卷\n" + preview.directory + "\n"
                + preview.count + " 个文件  ·  安装 " + Extract.units(preview.installed)
                + "  ·  临时占用 " + Extract.units(preview.packed)
                + "\n先校验数据，遇到异常会列出需重新获取的分卷。" );
        } else if (inspectError != null) {
            installInfo.setTextColor(RED);
            installInfo.setBackground(fill(0xffffeeeb, 14));
            installInfo.setText(inspectError);
        }
        start.setEnabled(!inspecting);
        if (wasBusy && !busy) doneAt = SystemClock.uptimeMillis();
        wasBusy = busy;
        boolean justDone = !busy && doneAt > 0 && SystemClock.uptimeMillis() - doneAt < 8000;
        start.setText(inspecting ? "正在识别安装包…" : inspectError != null ? "重新选择文件  ›"
                : source == null ? (busy ? "＋  添加下一个包" : justDone ? "解包完成 · 选择下一个安装包  ›" : "选择安装包或压缩包  ›")
                : install ? (busy ? "加入安装队列" : "直接安装") : (busy ? "加入解包队列" : "开始解包"));
        jobs.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (busy) {
            status.setText(
                a == null ? "队列已暂停" : a.src.getName() + "\n" + a.engine + "  ·  " + a.phase);
            int p = a == null ? -1 : a.percent;
            pct.setText(p < 0 ? "" : p + "%");
            progress.setIndeterminate(p < 0);
            progress.setProgress(Math.max(0, p));
            stats.setText(a == null ? "点击继续队列" : a.stats());
            cancel.setVisibility(a == null ? View.GONE : View.VISIBLE);
            queuePause.setText(Worker.waiting ? "继续队列" : "完成当前后暂停");
            String key = Worker.queue.toString();
            if (!lastQueue.equals(key)) {
                lastQueue = key;
                qList.removeAllViews();
                for (Extract e : Worker.queue) {
                    LinearLayout r = row();
                    flex(r, text(e.src.getName(), 13, INK, false), 0);
                    r.addView(click("移出", SUB, BG, v -> {
                        Worker.queue.remove(e);
                        if (Worker.queue.isEmpty())
                            Worker.waiting = false;
                        refresh();
                    }));
                    add(qList, r, 6);
                }
            }
        }
        String log = pref.getString("log", "");
        if (!log.equals(lastLog)) {
            lastLog = log;
            history();
        }
        for (Extract e : Worker.locked)
            if (!asking && "需要密码".equals(e.phase) && !isFinishing()) {
                e.phase = "等待密码";
                askPassword(e);
                break;
            }
    }
    void history() {
        hist.removeAllViews();
        JSONArray all = Worker.logs(this);
        if (all.length() == 0) {
            add(hist, text("完成后可在这里复制目录和 EXE 路径。", 13, SUB, false), 8);
            return;
        }
        int shown = histAll ? all.length() : Math.min(3, all.length());
        for (int j = 0; j < shown; j++) {
            JSONObject r = all.optJSONObject(j);
            if (r == null)
                continue;
            boolean ok = r.optBoolean("ok");
            LinearLayout c = card();
            String date =
                new SimpleDateFormat("MM-dd  HH:mm", Locale.CHINA).format(new Date(r.optLong("when")));
            add(c,
                text((ok ? (r.optBoolean("installed") ? "已安装" : "已提取") : "未完成") + "   ·   " + r.optString("engine") + "   ·   " + date,
                    12, ok ? TEAL : RED, true),
                0);
            add(c, text(r.optString("name"), 16, INK, true), 6);
            TextView msg = text(r.optString("summary"), 13, SUB, false);
            msg.setTextIsSelectable(true);
            add(c, msg, 6);
            String path = r.optString("dir");
            if (!path.isEmpty()) {
                add(c, text((ok ? "" : "部分文件 · ") + pretty(new File(path)), 13, SUB, false), 7);
                LinearLayout btns = row();
                flex(btns, click("复制目录", TEAL, SOFT, v -> copy(path)), 0);
                JSONArray xs = r.optJSONArray("exe");
                if (ok && xs != null && xs.length() > 0)
                    flex(btns, click("候选 EXE  ·  " + xs.length(), PAPER, TEAL, v -> {
                        String[] names = new String[xs.length()];
                        for (int i = 0; i < names.length; i++)
                            names[i] = xs.optString(i).substring(path.length() + 1);
                        new AlertDialog.Builder(this)
                            .setTitle("点选复制启动路径")
                            .setItems(names, (d, w) -> copy(xs.optString(w)))
                            .setNegativeButton("返回", null)
                            .show();
                    }), 7);
                add(c, btns, 11);
                if (ok && r.optBoolean("installed") && xs != null && xs.length() > 0) {
                    String main = xs.optString(0);
                    add(c, text("游戏主程序 · " + main.substring(path.length() + 1), 13, INK, false), 10);
                    add(c, click("复制主程序路径", TEAL, SOFT, v -> copy(main)), 7);
                }
                if (ok && (xs == null || xs.length() == 0))
                    add(c, text("未找到启动 EXE，可能还需在容器内安装。", 12, SUB, false), 7);
            } else if (r.optBoolean("pw")) {
                final String nm = r.optString("name");
                add(c, click("输入密码重试", PAPER, TEAL, v -> {
                    Extract t = null;
                    for (Extract e : Worker.locked)
                        if (e.src.getName().equals(nm)) {
                            t = e;
                            break;
                        }
                    if (t == null)
                        say("请重新选择这个安装包，再点“手动输入密码”");
                    else
                        askPassword(t);
                }), 10);
            }
            add(hist, c, 10);
        }
        if (all.length() > 3) {
            add(hist,
                click(histAll ? "收起，只看最近 3 条" : "查看全部  ·  " + all.length(), TEAL, SOFT, v -> {
                    histAll = !histAll;
                    history();
                }),
                10);
        }
    }
    void access() {
        new AlertDialog.Builder(this)
            .setTitle("允许访问手机文件？")
            .setMessage("原生引擎需要读取同目录分卷，并将游戏写到盖世游戏和 DroidDeck "
                        + "可见的位置。系统的“所有文件访问权限”范围较大；本应用没有联网权限，不会自动删除"
                        + "原包。可以拒绝或用后撤销。 ")
            .setNegativeButton("暂不授权", null)
            .setPositiveButton("前往设置",
                (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        } catch (Exception x) {
                            say("请手动开启所有文件访问权限");
                        }
                    }
                })
            .show();
    }
    void askPassword(final Extract waiting) {
        if (asking)
            return;
        final EditText box = new EditText(this);
        box.setSingleLine(true);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.setHint("解压密码");
        if (!password.isEmpty())
            box.setText(password);
        pad(box, 12, 8);
        asking = true;
        new AlertDialog.Builder(this)
            .setTitle(waiting == null ? "手动输入解压密码" : "这个安装包需要密码")
            .setMessage(waiting == null
                ? "只对加密安装包有效。密码只留在本次运行的内存中，不写入磁盘，也不会出现在记录里。"
                : waiting.src.getName() + "\n\n原包不会被修改。输入密码后会重新检查并解包。")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton(waiting == null ? "保存" : "重新解包", (d, w) -> {
                String value = box.getText().toString();
                password = value;
                pwRow.setText(value.isEmpty() ? "加密安装包？手动输入密码" : "已输入密码 · 点此修改");
                if (waiting != null) {
                    Worker.retry(waiting, value);
                    try {
                        startForegroundService(new Intent(Main.this, Worker.class));
                        say("已提交密码，重新解包");
                    } catch (Exception e) {
                        say("无法启动任务：" + e.getMessage());
                    }
                }
                refresh();
            })
            .setOnDismissListener(d -> asking = false)
            .show();
    }
    void start() {
        if (!Environment.isExternalStorageManager()) {
            access();
            return;
        }
        if (inspecting) return;
        if (source == null || inspectError != null) {
            browse(false);
            return;
        }
        if (!source.isFile()) {
            say("源文件不可读");
            return;
        }
        if (Worker.queue.size() >= 20) {
            say("队列已满");
            return;
        }
        Extract cur = Worker.active;
        if (cur != null && cur.src.equals(source)) {
            say("正在处理这个文件");
            return;
        }
        for (Extract e : Worker.queue)
            if (e.src.equals(source)) {
                say("已在队列中");
                return;
            }
        if (Worker.active == null && Worker.queue.isEmpty())
            Worker.waiting = false;
        File old = preview == null && password.isEmpty() ? Extract.findUnfinished(source, output) : null;
        if (old != null) {
            new AlertDialog.Builder(this)
                .setTitle("发现上次未完成目录")
                .setMessage("将逐个校验旧目录里的文件：完整且校验通过的直接复用，缺失或损坏的才重新解压。\n\n"
                    + pretty(old) + "\n\n请先退出正在运行的旧游戏目录；不会修改原安装包。")
                .setPositiveButton("继续上次解压", (d, w) -> submit(old))
                .setNeutralButton("全部重新解压", (d, w) -> submit(null))
                .setNegativeButton("取消", null)
                .show();
        } else {
            submit(null);
        }
    }
    void submit(File resume) {
        if (!Environment.isExternalStorageManager() || source == null) return;
        try {
            Intent task = new Intent(this, Worker.class)
                    .putExtra("input", source.toString())
                    .putExtra("out", output.toString())
                    .putExtra("threads", threads)
                    .putExtra("installMd5", preview == null ? null : preview.md5)
                    .putExtra("installDir", preview == null ? null : preview.directory)
                    .putExtra("password", password);
            if (resume != null) task.putExtra("resume", resume.toString());
            startForegroundService(task);
            source = null;
            preview = null;
            refresh();
            say("已提交，原包将保留");
            if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0
                && !pref.getBoolean("asked", false)) {
                pref.edit().putBoolean("asked", true).apply();
                requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 7);
            }
        } catch (Exception e) {
            say("未能启动任务：" + e.getMessage());
        }
    }
    void browse(boolean folder) {
        if (!Environment.isExternalStorageManager()) {
            access();
            return;
        }
        new Browser(folder).open();
    }
    class Browser {
        boolean folder;
        File current;
        int ticket;
        AlertDialog dialog;
        TextView path;
        ListView list;
        Browser(boolean f) {
            folder = f;
        }
        void open() {
            LinearLayout panel = col();
            pad(panel, 16, 8);
            LinearLayout chips = row();
            flex(chips, click("存储", TEAL, SOFT, v -> load(root)), 0);
            flex(chips, click("下载", TEAL, SOFT, v -> load(new File(root, "Download"))), 5);
            flex(chips, click("上一级", TEAL, SOFT, v -> {
                if (current != null && !root.equals(current))
                    load(current.getParentFile());
            }), 5);
            add(panel, chips, 0);
            path = text("", 12, SUB, false);
            add(panel, path, 10);
            list = new ListView(Main.this);
            panel.addView(
                list, -1, Math.min(dp(395), getResources().getDisplayMetrics().heightPixels / 2));
            AlertDialog.Builder b = new AlertDialog.Builder(Main.this)
                                        .setTitle(folder ? "选择输出位置" : "选择安装包或首卷")
                                        .setView(panel)
                                        .setNegativeButton("取消", null);
            if (folder)
                b.setPositiveButton("选此目录", (d, w) -> {
                     if (current != null && current.isDirectory()) {
                         output = current;
                         pref.edit().putString("out", output.toString()).apply();
                         refresh();
                     }
                 }).setNeutralButton("默认 PCGames", (d, w) -> {
                    output = new File(root, "PCGames");
                    pref.edit().remove("out").apply();
                    refresh();
                });
            dialog = b.show();
            File init =
                folder ? output : new File(pref.getString("last", new File(root, "Download").toString()));
            load(init.isDirectory() ? init : root);
        }
        void load(File dir) {
            if (dir == null)
                return;
            try {
                if (!Worker.inside(root, dir))
                    return;
            } catch (Exception e) {
                return;
            }
            current = dir;
            int id = ++ticket;
            path.setText(pretty(dir) + " · 读取中");
            list.setAdapter(null);
            io.execute(() -> {
                File[] arr = dir.listFiles();
                ArrayList<File> data = new ArrayList<>();
                HashSet<File> dirs = new HashSet<>();
                java.util.regex.Pattern filter =
                    java.util.regex.Pattern.compile("(?i).+\\.(exe|zip|zipx|rar|7z|001|iso|udf|bin|arc|"
                                                    + "cab|msi|tar|gz|bz2|xz|zst|wim|img|lzma)");
                if (arr != null)
                    for (File f : arr) {
                        String n = f.getName();
                        if (n.startsWith("."))
                            continue;
                        if (f.isDirectory()) {
                            dirs.add(f);
                            data.add(f);
                        } else if (!folder && filter.matcher(n).matches())
                            data.add(f);
                    }
                Collections.sort(data, (x, y) -> {
                    boolean a = dirs.contains(x), b = dirs.contains(y);
                    return a == b ? x.getName().compareToIgnoreCase(y.getName()) : a ? -1 : 1;
                });
                ArrayList<String> labels = new ArrayList<>();
                for (File x : data)
                    labels.add((dirs.contains(x) ? "▸   " : "    ") + x.getName()
                        + (dirs.contains(x) ? "" : "\n    " + Extract.units(x.length())));
                ui.post(() -> {
                    if (id != ticket || isDestroyed() || !dialog.isShowing())
                        return;
                    path.setText(pretty(dir)
                        + (arr == null             ? " · 不可读"
                                : data.size() == 0 ? " · 暂无可选项目"
                                                   : ""));
                    list.setAdapter(
                        new ArrayAdapter<>(Main.this, android.R.layout.simple_list_item_1, labels));
                    list.setOnItemClickListener((a, v, k, r) -> {
                        File f = data.get(k);
                        if (f.isDirectory())
                            load(f);
                        else {
                            select(f);
                            pref.edit().putString("last", dir.toString()).apply();
                            dialog.dismiss();
                            refresh();
                        }
                    });
                });
            });
        }
    }
    void about() {
        new AlertDialog.Builder(this)
            .setTitle("PC 解包大师   0.1.7")
            .setMessage("直接安装：将 XDGAME 同名 EXE 和所有 BIN 放在一起，任选一个。支持单卷和 part00.exe + part01.bin 等多卷 RAR5。点“直接安装”，默认写入 PCGames。多卷包先全部校验，核对失败会显示分卷名。安装时会额外占用全部数据卷大小的临时空间，不运行 Windows 程序。\n\n"
                        + "1. 加密安装包点“手动输入密码”，或在提示时输入。密码只存在本次运行的内存里，"
                        + "不写入磁盘，也不会出现在记录和日志中。取消提示后可随时从“最近任务”重新输入。\n\n"
                        + "2. 所有分卷放在同一目录。part0.exe + part1.bin 型 RAR 分卷可选任一卷，只需提交一次。其他 ZIP / RAR / 7z 选首卷，标准 Inno / GOG 选 EXE。独立 "
                        + "FreeArc 数据卷逐个提取，不会自动合并。\n\n3. "
                        + "选择位置，点击开始。进度和速度为估算，部分格式只显示耗时。仅在应用存活期间保留"
                        + "队列。\n\n4. 在盖世游戏或 DroidDeck 中浏览到提取目录，手动选择游戏 "
                        + "EXE。候选列表只供参考。\n\n5. 普通未加密的 7-Zip / RAR / ZIP 解包失败后，重新选择原包时若发现“未完成-”目录，可选“继续上次解压”：逐个核对旧文件 CRC，完整且匹配的直接复用，缺失或损坏的才重新解压。半截文件不能直接拼接，请先退出旧目录里运行的游戏。\n\n"
                        + "6. 解包失败时，程序会查找来源目录里的小型 MD5 校验清单（如“点我校验文件完整性.bat”、.md5、.sfv），核对分卷并在记录里显示需要重新下载的文件名。没有可用的校验清单时无法判断具体坏卷。\n\nISO、MSI "
                        + "只提取内部文件；不写注册表、不补运行库。新版 Inno、SREP 和 LOLZ "
                        + "高压包可能不支持。请改用原安装器。\n\n解包出错或中止时会保留部分文件，请确认后"
                        + "自行清理。只处理可信文件。\n\n独立中文界面 · 基于 BFE 的 InnoExtract / "
                        + "FreeArc 组件及 Termux 7-Zip。GPLv3；各组件保留原许可。")
            .setPositiveButton("知道了", null)
            .setNeutralButton("开源许可", (d, w) -> licenses())
            .show();
    }
    void licenses() {
        try {
            String[] names = getAssets().list("licenses");
            new AlertDialog.Builder(this)
                .setTitle("开源许可")
                .setItems(names,
                    (d, i) -> {
                        try (BufferedReader rd = new BufferedReader(new InputStreamReader(
                                 getAssets().open("licenses/" + names[i]), "UTF-8"))) {
                            StringBuilder s = new StringBuilder();
                            String line;
                            while ((line = rd.readLine()) != null) s.append(line).append('\n');
                            new AlertDialog.Builder(this)
                                .setTitle(names[i])
                                .setMessage(s)
                                .setPositiveButton("关闭", null)
                                .show();
                        } catch (Exception e) {
                            say("无法读取声明");
                        }
                    })
                .show();
        } catch (Exception e) {
            say("无法读取许可");
        }
    }
}
