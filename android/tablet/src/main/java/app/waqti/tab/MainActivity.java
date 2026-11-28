package app.waqti.tab;

import android.Manifest;
import android.app.Activity;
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

/** إعداد التابلت مرة وحدة: الرابط + الصلاحيات، وبعدها كل شي يصير من شاشة وقتي */
public class MainActivity extends Activity {
    private LinearLayout box;

    @Override protected void onCreate(Bundle b) { super.onCreate(b); }

    @Override protected void onResume() { super.onResume(); draw(); }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.START);
        t.setPadding(0, 12, 0, 12); return t;
    }

    private Button button(String s, Runnable r) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(v -> r.run()); return b;
    }

    private void draw() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Color.parseColor("#0b1220"));
        box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(60, 60, 60, 60); sv.addView(box);
        box.addView(text("⏱ وقتي للتابلت", 26, Color.WHITE));
        String link = LockService.link(this);
        if (link.isEmpty()) {
            box.addView(text("١) الصق «رابط المنظم» (من البرنامج في الكمبيوتر، أو من تطبيق وقتي في جوالك: ضغطة طويلة ← تغيير الرابط):", 17, Color.LTGRAY));
            EditText e = new EditText(this); e.setTextColor(Color.WHITE); e.setHint("https://nawafz2011-blip.github.io/waqti/msgs.html?...");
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
        box.addView(text("الصلاحيات (مرة وحدة):", 18, Color.WHITE));
        box.addView(button((overlay ? "✅ " : "١) ") + "الظهور فوق التطبيقات", () ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))));
        box.addView(button((battery ? "✅ " : "٢) ") + "تجاهل توفير البطارية", () -> {
            try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        }));
        box.addView(button((isAdmin ? "✅ " : "٣) ") + "منع حذف التطبيق (مدير الجهاز)", () -> {
            Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
            i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "عشان ما ينحذف وقتي بدون إذن الكبير");
            startActivity(i);
        }));
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        box.addView(text("هواوي: الإعدادات ← البطارية ← تشغيل التطبيقات ← «وقتي للتابلت» ← طفّ «الإدارة التلقائية» وشغّل الثلاث خيارات.", 15, Color.LTGRAY));
        if (overlay) {
            LockService.start(this);
            box.addView(text("✅ وقتي شغال. شاشة القفل تطلع فوق كل شي.", 17, Color.parseColor("#34d399")));
        } else {
            box.addView(text("لازم «الظهور فوق التطبيقات» أول.", 16, Color.parseColor("#fbbf24")));
        }
        setContentView(sv);
    }
}
