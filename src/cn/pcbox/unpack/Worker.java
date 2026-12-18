package cn.pcbox.unpack;
import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** One extraction at a time to avoid competing for flash bandwidth. */
public class Worker extends Service {
    static volatile Extract active;
    static volatile boolean waiting;
    static final ConcurrentLinkedQueue<Extract> queue = new ConcurrentLinkedQueue<>();
    /** Tasks paused because the archive is encrypted; kept until the user supplies a password. */
    static final java.util.List<Extract> locked = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Puts a paused task back in the queue; the caller starts this service again. */
    static void retry(Extract e, String password) {
        e.password = password == null ? "" : password;
        e.reset();
        locked.remove(e);
        if (!queue.contains(e))
            queue.add(e);
        waiting = false;
    }
    static final String CH = "extract", PREF = "pcbox";
    static final int ID = 41;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private NotificationManager nm;
    private PowerManager.WakeLock wake;
    private boolean closing;
    private int lastId;
    static JSONArray logs(Context c) {
        try {
            return new JSONArray(c.getSharedPreferences(PREF, 0).getString("log", "[]"));
        } catch (Exception bad) {
            return new JSONArray();
        }
    }
    static boolean inside(File root, File file) throws IOException {
        return file.getCanonicalFile().toPath().startsWith(root.getCanonicalFile().toPath());
    }
    public IBinder onBind(Intent i) {
        return null;
    }
    public void onCreate() {
        super.onCreate();
        nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
            new NotificationChannel(CH, "解包进度", NotificationManager.IMPORTANCE_LOW));
        wake = getSystemService(PowerManager.class)
                   .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pcbox:extract");
        wake.setReferenceCounted(false);
        // Clean only private staging archives left by an interrupted process, before the first job.
        File cache = getCacheDir();
        pool.submit(() -> {
            File[] stale = cache.listFiles(f -> f.getName().startsWith(Extract.TEMP_PREFIX)
                    && f.getName().endsWith(".rar") && f.isFile());
            if (stale != null) for (File f : stale) f.delete();
        });
    }
    Notification note(String title, String line, int pct, boolean busy) {
        Intent open = new Intent(this, Main.class)
                          .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification.Builder b =
            new Notification.Builder(this, CH)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(line)
                .setOnlyAlertOnce(true)
                .setOngoing(busy)
                .setAutoCancel(!busy)
                .setContentIntent(PendingIntent.getActivity(
                    this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (busy)
            b.setProgress(100, Math.max(0, pct), pct < 0);
        return b.build();
    }
    public int onStartCommand(Intent i, int flags, int id) {
        lastId = id;
        startForeground(ID, note("PC 解包大师", "准备任务", -1, true));
        if (i != null && i.hasExtra("input")) {
            File from = new File(i.getStringExtra("input")), to = new File(i.getStringExtra("out"));
            int n = i.getIntExtra("threads", 6);
            Extract task = new Extract(new File(getApplicationInfo().nativeLibraryDir), getCacheDir(),
                from, to, n == 8 || n == 4 ? n : 6);
            task.password = i.getStringExtra("password");
            task.expectedMd5 = i.getStringExtra("installMd5");
            task.expectedDir = i.getStringExtra("installDir");
            String resume = i.getStringExtra("resume");
            if (resume != null) task.resumeDir = new File(resume);
            queue.add(task);
        }
        next();
        return START_NOT_STICKY;
    }
    final Runnable tick = new Runnable() {
        public void run() {
            Extract e = active;
            if (e == null || closing)
                return;
            if (e.started != 0 && e.parent.getUsableSpace() < (192L << 20)) {
                e.cancel();
                e.phase = "磁盘空间不足";
            }
            nm.notify(ID, note(e.src.getName(), e.phase + "  ·  " + e.stats(), e.percent, true));
            ui.postDelayed(this, 1200);
        }
    };
    void next() {
        if (closing || active != null)
            return;
        if (waiting || queue.isEmpty()) {
            if (wake.isHeld())
                wake.release();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(lastId);
            return;
        }
        Extract e = queue.poll();
        if (e == null)
            return;
        active = e;
        wake.acquire(6L * 60 * 60 * 1000);
        ui.post(tick);
        pool.submit(() -> {
            String msg = null;
            boolean needPw = false;
            try {
                File root = Environment.getExternalStorageDirectory();
                if (!Environment.isExternalStorageManager() || !inside(root, e.src)
                    || !inside(root, e.parent)
                    || (e.resumeDir != null && !inside(root, e.resumeDir)))
                    throw new IOException("需要内部存储的文件访问权限");
                e.execute();
            } catch (Exception x) {
                needPw = x instanceof Extract.NeedPassword;
                msg = e.stopped ? (e.phase.equals("磁盘空间不足") ? e.phase : "已取消") : x.getMessage();
                if (msg == null || msg.isEmpty())
                    msg = "提取中断，请检查压缩包";
            }
            final String err = msg;
            final boolean ask = needPw;
            ui.post(() -> done(e, err, ask));
        });
    }
    void done(Extract e, String err, boolean needPw) {
        ui.removeCallbacks(tick);
        if (closing)
            return;
        boolean ok = err == null && e.result != null;
        String path = ok ? e.result.getAbsolutePath() : "";
        if (!ok && e.partial != null && e.partial.isDirectory()) {
            File dest = new File(e.parent,
                "未完成-" + Extract.stem(e.src.getName()) + "-"
                    + UUID.randomUUID().toString().substring(0, 8));
            path = (!dest.exists() && e.partial.renameTo(dest) ? dest : e.partial).getAbsolutePath();
        }
        if (needPw) {
            e.phase = "需要密码";
            if (!locked.contains(e))
                locked.add(e);
        }
        try {
            JSONObject row = new JSONObject();
            row.put("name", e.src.getName())
                .put("dir", path)
                .put("ok", ok)
                .put("installed", ok && e.installed)
                .put("pw", needPw)
                .put("when", System.currentTimeMillis())
                .put("engine", e.engine)
                .put("summary", ok ? e.stats() : err);
            JSONArray exes = new JSONArray();
            if (ok)
                for (int k = 0; k < Math.min(10, e.launch.size()); k++) exes.put(e.candidate(k));
            row.put("exe", exes);
            JSONArray old = logs(this), save = new JSONArray().put(row);
            for (int j = 0; j < Math.min(19, old.length()); j++) save.put(old.get(j));
            getSharedPreferences(PREF, 0).edit().putString("log", save.toString()).apply();
        } catch (JSONException ignored) {
        }
        nm.notify(ID + 1,
            note(needPw ? "需要密码" : ok ? e.phase : "未完成",
                e.src.getName() + " · " + (ok ? e.stats() : err), 100, false));
        active = null;
        next();
    }
    public void onDestroy() {
        closing = true;
        ui.removeCallbacksAndMessages(null);
        if (active != null) {
            active.cancel();
            active = null;
        }
        pool.shutdownNow();
        if (wake.isHeld())
            wake.release();
        super.onDestroy();
    }
}
