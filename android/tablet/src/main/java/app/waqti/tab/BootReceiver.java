package app.waqti.tab;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** التابلت اشتغل (أو التطبيق تحدّث): نرجّع شاشة وقتي */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (a != null && !a.equals(Intent.ACTION_MY_PACKAGE_REPLACED))      // نسجّل إن وقتي اشتغل بروحه بعد هالتشغيل
            LockService.prefs(c).edit().putLong("auto_boot", LockService.bootCount(c)).apply();
        if (!LockService.link(c).isEmpty()) LockService.start(c);
    }
}
