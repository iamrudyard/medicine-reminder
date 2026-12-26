package app.medicinereminder;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/** Receives due alarms and the buttons on notifications. */
public final class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_FIRE = "app.medicinereminder.FIRE";
    static final String ACTION_TAKEN = "app.medicinereminder.TAKEN";
    static final String ACTION_SNOOZE = "app.medicinereminder.SNOOZE";

    static PendingIntent pending(Context context, String action, long id) {
        Intent i = new Intent(context, AlarmReceiver.class).setAction(action).setData(Alarms.uri(id));
        return PendingIntent.getBroadcast(context, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ACTION_FIRE.equals(action)) {
            // Keeps the CPU awake between this receiver returning and the service starting.
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "medicinereminder:handoff").acquire(15000);
            Alarms.sync(context);
        } else if (intent.getData() != null) {
            long id = Long.parseLong(intent.getData().getSchemeSpecificPart());
            if (ACTION_TAKEN.equals(action)) Alarms.taken(context, id);
            if (ACTION_SNOOZE.equals(action)) Alarms.snooze(context, id);
        }
    }
}
