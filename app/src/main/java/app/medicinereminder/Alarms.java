package app.medicinereminder;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * The single place where reminder state changes and system alarms are set. Everything runs on the
 * main thread. {@link #sync} is safe to call at any time and from any trigger.
 */
final class Alarms {
    private static final String TAG = "Alarms";
    private static final List<Runnable> listeners = new ArrayList<>();

    private Alarms() {}

    /** Rings what is due, reports what was missed, and re-registers every alarm with the system. */
    static void sync(Context context) {
        Store store = Store.get(context);
        long now = System.currentTimeMillis();
        boolean ringing = false;
        for (Reminder r : store.all()) {
            List<Long> missed = new ArrayList<>();
            r.advance(now, TimeZone.getDefault(), missed);
            for (long due : missed) store.record(r, due, Dose.MISSED, 0);
            // Persist before arming, so a crash can never leave an alarm the database doesn't know.
            store.save(r);
            arm(context, r);
            if (!missed.isEmpty()) Notifications.showMissed(context, r);
            if (r.isRinging()) {
                Notifications.cancel(context, r.id);
                ringing = true;
            }
        }
        if (ringing) startRinging(context);
        SheetSync.request(context);
        changed();
    }

    static void save(Context context, Reminder r) {
        r.computeNext(System.currentTimeMillis(), TimeZone.getDefault());
        Store.get(context).save(r);
        arm(context, r);
        changed();
    }

    /** Drops a dose the user turned off, rescheduled or deleted before answering its alarm. */
    static void abandonPending(Context context, Reminder r) {
        if (!r.isPending()) return;
        Store.get(context).record(r, r.lastDue, Dose.MISSED, 0);
        r.clearPending();
        SheetSync.request(context);
    }

    /** Changes a missed dose in the history to taken. */
    static void correct(Context context, Dose d, long takenAt) {
        Store store = Store.get(context);
        store.setTaken(d.id, takenAt);
        Reminder r = store.find(d.reminderId);
        if (r != null && r.lastDue == d.due && !r.isPending()) {
            r.take(takenAt);
            store.save(r);
            Notifications.cancel(context, r.id);
        }
        SheetSync.request(context);
        changed();
    }

    static void delete(Context context, long id) {
        Reminder r = Store.get(context).find(id);
        if (r != null) abandonPending(context, r);
        Store.get(context).delete(id);
        manager(context).cancel(firePending(context, id));
        Notifications.cancel(context, id);
        changed();
    }

    static void taken(Context context, long id) {
        Reminder r = Store.get(context).find(id);
        Notifications.cancel(context, id);
        if (r == null || (r.lastEvent == Reminder.EVENT_TAKEN && !r.isPending())) return;
        long now = System.currentTimeMillis();
        Store.get(context).record(r, r.lastDue, Dose.TAKEN, now);
        r.take(now);
        save(context, r);
        SheetSync.request(context);
    }

    static void snooze(Context context, long id) {
        Reminder r = Store.get(context).find(id);
        if (r == null || !r.isRinging()) return;
        r.snooze(System.currentTimeMillis());
        save(context, r);
    }

    static boolean canBeExact(Context context) {
        return Build.VERSION.SDK_INT < 31 || manager(context).canScheduleExactAlarms();
    }

    private static void arm(Context context, Reminder r) {
        AlarmManager am = manager(context);
        PendingIntent fire = firePending(context, r.id);
        long at = r.trigger();
        if (at == 0) {
            am.cancel(fire);
            return;
        }
        try {
            if (canBeExact(context)) {
                PendingIntent show = PendingIntent.getActivity(context, 0,
                        new Intent(context, MainActivity.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                // Alarm-clock alarms are exempt from Doze and battery saver.
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), fire);
                return;
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Exact alarm refused, using an inexact one", e);
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
    }

    private static void startRinging(Context context) {
        if (AlarmService.isRunning()) return; // changed() refreshes it
        Intent service = new Intent(context, AlarmService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(service);
            } else {
                context.startService(service);
            }
        } catch (IllegalStateException e) {
            // The system refused a background start. A notification is the best we can still do.
            Log.e(TAG, "Could not start the alarm", e);
            for (Reminder r : Store.get(context).ringing()) Notifications.showDue(context, r);
        }
    }

    private static PendingIntent firePending(Context context, long id) {
        return AlarmReceiver.pending(context, AlarmReceiver.ACTION_FIRE, id);
    }

    static Uri uri(long id) {
        return Uri.parse("reminder:" + id);
    }

    private static AlarmManager manager(Context context) {
        return (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    }

    static void addListener(Runnable r) {
        listeners.add(r);
    }

    static void removeListener(Runnable r) {
        listeners.remove(r);
    }

    static void changed() {
        for (Runnable r : new ArrayList<>(listeners)) r.run();
    }
}
