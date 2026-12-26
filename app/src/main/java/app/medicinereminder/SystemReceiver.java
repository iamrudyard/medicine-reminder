package app.medicinereminder;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-registers alarms after a restart, an app update, or a clock or time zone change. */
public final class SystemReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // The action is irrelevant: sync() derives everything from the stored state and the clock.
        Alarms.sync(context);
    }
}
