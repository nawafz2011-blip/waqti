package app.waqti.tab;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.admin.DevicePolicyManager;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** «الإعدادات والتجهيز»: كل خطوة جنبها ✅ تمت أو ❌ باقي، وزر يفتحها مباشرة */
public class MainActivity extends Activity {
    private LinearLayout box;

    @Override protected void onResume() { super.onResume(); draw(); }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.START);
        t.setPadding(0, 10, 0, 10); return t;
    }

    private Button button(String s, Runnable r) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(v -> r.run()); return b;
    }

    /** سطر في القائمة: الحالة + اسم الخطوة + زر يفتحها */
    private void step(String n, String title, Boolean done, String hint, Runnable open) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(24, 18, 24, 18); row.setBackgroundColor(Color.parseColor("#131c30"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, 16); row.setLayoutParams(lp);
        String mark = done == null ? "⚠️" : done ? "✅" : "❌";
        String state = done == null ? "سوّها بيدك (ما أقدر أتأكد منها)" : done ? "تمت" : "باقي";
        row.addView(text(mark + "  " + n + " " + title + " · " + state, 18,
                done == null ? Color.parseColor("#fbbf24") : done ? Color.parseColor("#34d399") : Color.parseColor("#f87171")));
        if (hint != null) row.addView(text(hint, 14, Color.LTGRAY));
        if (open != null && (done == null || !done)) row.addView(button("افتحها", open));
        box.addView(row);
    }

    private void draw() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Color.parseColor("#0b1220"));
        box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(60, 50, 60, 60); sv.addView(box);
        box.addView(text("⏱ وقتي للتابلت · الإعدادات والتجهيز", 24, Color.WHITE));
        String link = LockService.link(this);
        if (link.isEmpty()) {
            box.addView(text("١) الصق «رابط المنظم» (أو الرابط القصير اللي فيه a=waqti-admin-...):", 17, Color.LTGRAY));
            EditText e = new EditText(this); e.setTextColor(Color.WHITE); e.setHint("https://nawafz2011-blip.github.io/waqti/msgs.html?a=waqti-admin-...");
            try {
                CharSequence c = ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip().getItemAt(0).getText();
                if (c != null && c.toString().contains("a=waqti-admin-")) e.setText(c);
            } catch (Exception ignored) { }
            box.addView(e);
            TextView err = text("", 15, Color.parseColor("#f87171"));
            box.addView(button("حفظ", () -> {
                String s = e.getText().toString().trim();
                String a = Uri.parse(s).getQueryParameter("a");
                if (a == null || !a.startsWith("waqti-admin-")) { err.setText("هذا مو رابط المنظم. لازم يكون فيه a=waqti-admin-"); return; }
                LockService.prefs(this).edit().putString("link", s).apply();
                draw();
            }));
            box.addView(err);
            setContentView(sv);
            return;
        }
        boolean overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean battery = Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(getPackageName());
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(this, AdminReceiver.class);
        boolean isAdmin = dpm.isAdminActive(admin);
        boolean notif = ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).areNotificationsEnabled();
        boolean huawei = LockService.prefs(this).getBoolean("huawei_done", false);
        boolean bootKnown = LockService.prefs(this).getBoolean("boot_known", false);
        boolean bootAuto = LockService.prefs(this).getBoolean("boot_auto", false);

        step("١)", "الرابط", true, null, null);
        step("٢)", "الظهور فوق التطبيقات", overlay, "عشان شاشة القفل تطلع فوق الألعاب", () ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        step("٣)", "تجاهل توفير البطارية", battery, "عشان وقتي ما يوقف", () -> {
            try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        });
        String hw = "الإعدادات ← البطارية ← تشغيل التطبيقات ← «وقتي للتابلت» ← طفّ «إدارة تلقائية» وشغّل الثلاث خيارات ← موافق";
        if (bootKnown && !bootAuto) hw = "⚠️ بعد آخر إعادة تشغيل، وقتي ما اشتغل بروحه! " + hw + "، وبعدين أعد تشغيل التابلت عشان نتأكد";
        else if (bootKnown) hw = "بعد آخر إعادة تشغيل، وقتي اشتغل بروحه";
        step("٤)", "هواوي: تشغيل التطبيقات", bootKnown ? Boolean.valueOf(bootAuto) : huawei ? Boolean.TRUE : null, hw, this::openHuawei);
        if (!huawei && !bootKnown) box.addView(button("✅ سويت خطوة هواوي", () -> { LockService.prefs(this).edit().putBoolean("huawei_done", true).apply(); draw(); }));
        step("٥)", "منع حذف التطبيق (مدير الجهاز)", isAdmin, "عشان ما ينحذف وقتي بسهولة", () -> {
            Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
            i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "عشان ما ينحذف وقتي بدون إذن الكبير");
            startActivity(i);
        });
        step("٦)", "الإشعارات", notif, null, () -> {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        });
        boolean canInstall = Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
        step("٧)", "السماح بتثبيت التحديثات", canInstall, "عشان التحديثات تتثبت بضغطة وحدة من شاشة الكبير", () ->
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))));
        step("٨)", "الوصول لبيانات الاستخدام", LockService.usageAllowed(this), "عشان وقتي يعرف أي تطبيق مفتوح ويمنع الممنوع", () -> {
            try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
        });
        if (overlay) {
            LockService.start(this);
            box.addView(text("✅ وقتي شغال على التابلت.", 18, Color.parseColor("#34d399")));
            box.addView(button("↩ رجوع لوقتي", () -> {
                startService(new Intent(this, LockService.class).setAction("relock"));
                finish();
            }));
        } else {
            box.addView(text("لازم خطوة ٢ أول عشان يشتغل.", 16, Color.parseColor("#fbbf24")));
        }
        setContentView(sv);
    }

    /** صفحة «تشغيل التطبيقات» في هواوي (تختلف بين الأجهزة، فنجرب أكثر من وحدة) */
    private void openHuawei() {
        String[][] tries = {
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"}};
        for (String[] t : tries) {
            try { startActivity(new Intent().setComponent(new ComponentName(t[0], t[1]))); return; } catch (Exception ignored) { }
        }
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }
}
