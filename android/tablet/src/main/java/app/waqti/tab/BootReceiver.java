package app.waqti.tab;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** التابلت اشتغل (أو التطبيق تحدّث): نرجّع شاشة وقتي */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!LockService.link(c).isEmpty()) LockService.start(c);
    }
}
