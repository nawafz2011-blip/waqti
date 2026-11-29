package app.waqti.tab;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.OutputStream;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import java.util.HashSet;
import java.util.Set;
import java.util.Arrays;

/**
 * شاشة وقتي فوق كل التطبيقات: صفحة tablet.html (من الموقع، فتتحدث بروحها) داخل نافذة فوق كل شي.
 * الصفحة تقول لنا الوضع: full (تغطي الشاشة) / bubble (عداد صغير فوق اللعبة) / mini / toast / hidden
 */
public class LockService extends Service {
    static final String SITE = "https://nawafz2011-blip.github.io/waqti/";
    private WindowManager wm;
    private WebView web;
    private WindowManager.LayoutParams lp;
    private String mode = "";
    private String html = "";
    private final Handler ui = new Handler(Looper.getMainLooper());

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("waqti-tab", MODE_PRIVATE); }
    static String link(Context c) { return prefs(c).getString("link", ""); }

    /** عدد مرات تشغيل التابلت (من النظام) عشان نعرف إذا انعاد تشغيله */
    static long bootCount(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT); }
        catch (Exception e) { return -2; }
    }
    private volatile String bootNews = "";

    /** أول ما يشتغل وقتي: هل هذا تشغيل جديد للتابلت؟ واشتغل بروحه ولا أحد فتحه؟ */
    private void checkBoot() {
        SharedPreferences p = prefs(this);
        long k = bootCount(this), seen = p.getLong("seen_boot", -1);
        if (k < 0 || seen == k) return;
        boolean auto = p.getLong("auto_boot", -9) == k;
        p.edit().putLong("seen_boot", k).apply();
        if (seen == -1) return;                     // أول مرة بعد التثبيت: ما نعرف شي للحين
        p.edit().putBoolean("boot_known", true).putBoolean("boot_auto", auto).apply();
        try {
            bootNews = new org.json.JSONObject().put("auto", auto)
                    .put("mins", android.os.SystemClock.elapsedRealtime() / 60000).toString();
        } catch (Exception ignored) { }
    }

    static void start(Context c) {
        Intent i = new Intent(c, LockService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        foreground();
        if (intent != null && "relock".equals(intent.getAction()) && web != null) {     // رجع من الإعدادات: نرجّع القفل
            web.evaluateJavascript("window.relock && window.relock()", null);
            return START_STICKY;
        }
        checkBoot();
        if (web == null && (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this))) {
            makeWindow();
            new Thread(this::firstLoad).start();
            registerScreen();
            ui.postDelayed(this::checkUpdate, 30 * 60 * 1000L);
            new Thread(this::checkApk).start();
            blocked = new HashSet<>(Arrays.asList(prefs(this).getString("blocked", "").split(",")));
            blocked.remove("");
            new Thread(this::watchApps).start();
        }
        return START_STICKY;
    }

    private void foreground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel("bg", "وقتي يشتغل", NotificationManager.IMPORTANCE_MIN));
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "bg") : new Notification.Builder(this);
        Notification n = b.setSmallIcon(R.drawable.ic_stat).setContentTitle("وقتي").setContentText("التابلت تحت إدارة وقتي")
                .setOngoing(true).setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE)).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void makeWindow() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // الحجم ثابت 1:1 (ما يصغّر الصفحة لما تصغر النافذة للعداد)
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        web.setInitialScale(Math.round(getResources().getDisplayMetrics().density * 100));
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "WaqtiTab");
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.RIGHT;
        wm.addView(web, lp);
        mode = "full";
    }

    /** وضع النافذة حسب اللي تطلبه الصفحة */
    void applyMode(String m) {
        if (wm == null || m.equals(mode)) return;
        mode = m;
        int nf = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        int base = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        lp.x = dp(12); lp.y = dp(12);
        switch (m) {
            case "full":       // شاشة القفل/الصلاة/الرسالة: تغطي كل شي، وتقدر تكتب فيها (الكيبورد)
                lp.width = lp.height = WindowManager.LayoutParams.MATCH_PARENT; lp.x = lp.y = 0; lp.flags = base; break;
            case "bubble":     // عداد صغير فوق اللعبة: اللعبة تاخذ اللمس برا العداد
                lp.width = dp(250); lp.height = dp(178); lp.flags = base | nf; break;
            case "mini":
                lp.width = dp(64); lp.height = dp(64); lp.flags = base | nf; break;
            case "toast":
                lp.width = dp(560); lp.height = dp(200); lp.flags = base | nf; break;
            default:           // hidden
                lp.width = 1; lp.height = 1; lp.flags = base | nf | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        try { wm.updateViewLayout(web, lp); } catch (Exception ignored) { }
    }

    class Bridge {
        @JavascriptInterface public void setMode(String m) { ui.post(() -> applyMode(m == null ? "full" : m)); }
        @JavascriptInterface public int version() { return 5; }
        /** خبر إعادة التشغيل (مرة وحدة): {"auto":true/false,"mins":..} أو فاضي */
        @JavascriptInterface public String bootNews() { String s = bootNews; bootNews = ""; return s; }
        /** كل التطبيقات اللي لها أيقونة في التابلت: [{p: الحزمة, n: الاسم}] */
        @JavascriptInterface public String apps() { return appList(); }
        /** التطبيقات الممنوعة الحين (الصفحة تحسبها: «ممنوع دايم» + «بدون وقت» لما ما أحد يلعب) */
        @JavascriptInterface public void setBlocked(String csv) {
            Set<String> s = new HashSet<>(Arrays.asList((csv == null ? "" : csv).split(",")));
            s.remove(""); s.remove(getPackageName());
            blocked = s;
            prefs(LockService.this).edit().putString("blocked", csv == null ? "" : csv).apply();
        }
        /** هل خطوة ٨ (الوصول لبيانات الاستخدام) متفعّلة */
        @JavascriptInterface public boolean usageOk() { return usageAllowed(LockService.this); }
        /** رقم التحديث الجاهز للتثبيت (0 = ما فيه) */
        @JavascriptInterface public int updateReady() { return apkReady; }
        /** الكبير ضغط «ثبّت التحديث» (بعد رمزه) */
        @JavascriptInterface public void installUpdate() {
            ui.post(() -> { applyMode("hidden"); new Thread(LockService.this::installApk).start(); });
        }
        /** الكبير ضغط «الإعدادات والتجهيز» (بعد رمزه): نخفي وقتي شوي ونفتح شاشة الصلاحيات */
        @JavascriptInterface public void openSetup() {
            ui.post(() -> {
                applyMode("hidden");
                startActivity(new Intent(LockService.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            });
        }
    }

    private String pageUrl() {
        Uri u = Uri.parse(link(this));
        String a = u.getQueryParameter("a"), t = u.getQueryParameter("t");
        return SITE + "tablet.html?a=" + (a == null ? "" : a) + "&t=" + (t == null ? "" : t);
    }

    /** الصفحة: من الموقع (آخر نسخة) ونحفظها، ولو ما فيه نت ناخذ المحفوظة أو اللي داخل التطبيق */
    private void firstLoad() {
        File f = new File(getFilesDir(), "tablet.html");
        String fresh = download();
        if (fresh != null) { save(f, fresh); html = fresh; }
        else if (f.exists()) html = read(f);
        else html = asset();
        ui.post(() -> web.loadDataWithBaseURL(pageUrl(), html, "text/html", "utf-8", null));
    }

    private void checkUpdate() {
        new Thread(() -> {
            String fresh = download();
            if (fresh != null && !fresh.equals(html)) {
                save(new File(getFilesDir(), "tablet.html"), fresh);
                html = fresh;
                ui.post(() -> web.loadDataWithBaseURL(pageUrl(), html, "text/html", "utf-8", null));
            }
        }).start();
        ui.postDelayed(this::checkUpdate, 30 * 60 * 1000L);
    }

    private String download() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(SITE + "tablet.html?v=" + System.currentTimeMillis()).openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) return null;
            String s = new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
            return s.contains("وقتي") ? s : null;
        } catch (Exception e) { return null; }
    }

    private String asset() {
        try (InputStream in = getAssets().open("tablet.html")) { return new String(readAll(in), StandardCharsets.UTF_8); }
        catch (Exception e) { return "<html><body style='background:#0b1220;color:#fff'>وقتي</body></html>"; }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }
    private static void save(File f, String s) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { } }
    private static String read(File f) { try (InputStream in = new java.io.FileInputStream(f)) { return new String(readAll(in), StandardCharsets.UTF_8); } catch (Exception e) { return ""; } }

    // ===== تحديث التطبيق: ينزل بروحه، والتثبيت بضغطة من الكبير =====
    static final String REL = "https://github.com/nawafz2011-blip/waqti/releases/download/apk/";
    private volatile int apkReady = 0;

    private int myVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) { return 0; }
    }

    private void checkApk() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(REL + "version.json").openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(20000);
            String js = new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
            int latest = new org.json.JSONObject(js).optInt("tablet", 0);
            File f = new File(getFilesDir(), "update.apk");
            if (latest > myVersion()) {
                if (!f.exists() || prefs(this).getInt("apk_ver", 0) != latest) {
                    HttpURLConnection d = (HttpURLConnection) new URL(REL + "waqti-tablet.apk").openConnection();
                    d.setConnectTimeout(10000); d.setReadTimeout(60000);
                    byte[] b = readAll(d.getInputStream());
                    if (b.length < 10000) return;
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
                    prefs(this).edit().putInt("apk_ver", latest).apply();
                }
                apkReady = latest;
            } else {
                apkReady = 0;
                if (f.exists()) f.delete();
            }
        } catch (Exception ignored) {
        } finally {
            ui.postDelayed(() -> new Thread(this::checkApk).start(), 6 * 3600 * 1000L);
        }
    }

    private void installApk() {
        try {
            File f = new File(getFilesDir(), "update.apk");
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            int id = pi.createSession(sp);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (OutputStream out = s.openWrite("waqti", 0, f.length()); InputStream in = new java.io.FileInputStream(f)) {
                    byte[] b = new byte[65536]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    s.fsync(out);
                }
                Intent i = new Intent(this, InstallReceiver.class);
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getBroadcast(this, id, i, fl).getIntentSender());
            }
        } catch (Exception e) {
            // ما قدر: نفتح صفحة السماح بتثبيت التطبيقات
            ui.post(() -> {
                try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception ignored) { }
            });
        }
    }

    // ===== منع التطبيقات =====
    private volatile Set<String> blocked = new HashSet<>();

    static boolean usageAllowed(Context c) {
        try {
            AppOpsManager ao = (AppOpsManager) c.getSystemService(APP_OPS_SERVICE);
            int m = Build.VERSION.SDK_INT >= 29
                    ? ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName())
                    : ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName());
            return m == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    private String appList() {
        try {
            PackageManager pm = getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.TreeMap<String, String> m = new java.util.TreeMap<>();
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                String p = r.activityInfo.packageName;
                if (p.equals(getPackageName())) continue;
                m.put(r.loadLabel(pm).toString() + "\u0000" + p, p);
            }
            org.json.JSONArray a = new org.json.JSONArray();
            java.util.HashSet<String> seen = new java.util.HashSet<>();
            for (java.util.Map.Entry<String, String> e : m.entrySet()) {
                if (!seen.add(e.getValue())) continue;
                a.put(new org.json.JSONObject().put("p", e.getValue()).put("n", e.getKey().substring(0, e.getKey().indexOf('\u0000'))));
            }
            return a.toString();
        } catch (Exception e) { return "[]"; }
    }

    private String label(String p) {
        try { PackageManager pm = getPackageManager(); return pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(); }
        catch (Exception e) { return p; }
    }

    /** كل ثانية: أي تطبيق قدام؟ لو ممنوع نرجّعه للشاشة الرئيسية ونطلّع «ممنوع» */
    private void watchApps() {
        UsageStatsManager us = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        String fg = null; long from = System.currentTimeMillis() - 60000, kickedAt = 0;
        while (true) {
            try {
                Thread.sleep(800);
                if (us == null || !usageAllowed(this)) { from = System.currentTimeMillis() - 60000; continue; }
                long now = System.currentTimeMillis();
                UsageEvents ev = us.queryEvents(from, now);
                UsageEvents.Event e = new UsageEvents.Event();
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e);
                    if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) fg = e.getPackageName();
                }
                from = now - 1000;
                Set<String> b = blocked;
                if (fg != null && b.contains(fg) && now - kickedAt > 1500) {
                    kickedAt = now;
                    final String p = fg, n = label(fg);
                    ui.post(() -> {
                        try { startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
                        if (web != null) web.evaluateJavascript("window.onBlockedApp && window.onBlockedApp(" + org.json.JSONObject.quote(p) + "," + org.json.JSONObject.quote(n) + ")", null);
                    });
                }
            } catch (Exception ignored) { }
        }
    }

    /** الشاشة طفت/اشتغلت: الوقت ما ينحسب والشاشة طافية */
    private void registerScreen() {
        IntentFilter f = new IntentFilter(); f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                boolean on = Intent.ACTION_SCREEN_ON.equals(i.getAction());
                if (web != null) web.evaluateJavascript("window.onScreen && window.onScreen(" + on + ")", null);
            }
        }, f);
    }

    @Override public void onDestroy() {
        try { if (wm != null && web != null) wm.removeView(web); } catch (Exception ignored) { }
        super.onDestroy();
        start(this);                     // لو انقفل: نرجع على طول
    }
}
