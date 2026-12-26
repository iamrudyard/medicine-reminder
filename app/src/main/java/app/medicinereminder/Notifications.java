package app.medicinereminder;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.List;

final class Notifications {
    static final int RINGING_ID = 1;
    private static final int REMINDER_ID = 2;
    private static final String CHANNEL_RINGING = "ringing";
    private static final String CHANNEL_MISSED = "missed";

    private Notifications() {}

    /** The notification behind a ringing alarm; it opens the full-screen alarm when the phone is idle. */
    static Notification ringing(Context context, List<Reminder> ringing) {
        Notification.Builder b = builder(context, CHANNEL_RINGING)
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (ringing.isEmpty()) return b.setContentTitle(context.getString(R.string.app_name)).build();

        Reminder first = ringing.get(0);
        String text = first.dosage + " · " + Format.time(context, first.hour, first.minute);
        if (ringing.size() > 1) {
            int more = ringing.size() - 1;
            text += " · " + context.getResources().getQuantityString(R.plurals.more_due, more, more);
        }
        PendingIntent open = PendingIntent.getActivity(context, 1,
                new Intent(context, AlarmActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return b.setContentTitle(context.getString(R.string.time_for, first.name))
                .setContentText(text)
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .addAction(action(context, R.string.taken, AlarmReceiver.ACTION_TAKEN, first.id))
                .addAction(action(context, R.string.snooze, AlarmReceiver.ACTION_SNOOZE, first.id))
                .build();
    }

    static void showMissed(Context context, Reminder r) {
        show(context, r, context.getString(R.string.missed_title, r.name),
                context.getString(R.string.missed_text, r.dosage, Format.when(context, r.lastDue)));
    }

    /** Fallback when the alarm itself could not be started. */
    static void showDue(Context context, Reminder r) {
        show(context, r, context.getString(R.string.time_for, r.name), r.dosage);
    }

    private static void show(Context context, Reminder r, String title, String text) {
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager(context).notify(tag(r.id), REMINDER_ID, builder(context, CHANNEL_MISSED)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(action(context, R.string.mark_taken, AlarmReceiver.ACTION_TAKEN, r.id))
                .build());
    }

    static void cancel(Context context, long id) {
        manager(context).cancel(tag(id), REMINDER_ID);
    }

    private static String tag(long id) {
        return "reminder-" + id;
    }

    private static Notification.Action action(Context context, int label, String action, long id) {
        return new Notification.Action.Builder(null, context.getString(label),
                AlarmReceiver.pending(context, action, id)).build();
    }

    @SuppressWarnings("deprecation")
    private static Notification.Builder builder(Context context, String channel) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            createChannels(context);
            b = new Notification.Builder(context, channel);
        } else {
            b = new Notification.Builder(context).setPriority(Notification.PRIORITY_MAX);
            if (channel.equals(CHANNEL_MISSED)) b.setDefaults(Notification.DEFAULT_ALL);
        }
        return b.setSmallIcon(R.drawable.ic_pill)
                .setColor(context.getColor(R.color.primary))
                .setVisibility(Notification.VISIBILITY_PUBLIC);
    }

    private static void createChannels(Context context) {
        NotificationChannel ringing = new NotificationChannel(CHANNEL_RINGING,
                context.getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH);
        // AlarmService plays the sound itself, on the alarm volume and in a loop.
        ringing.setSound(null, null);
        ringing.enableVibration(false);
        NotificationChannel missed = new NotificationChannel(CHANNEL_MISSED,
                context.getString(R.string.channel_missed), NotificationManager.IMPORTANCE_HIGH);
        manager(context).createNotificationChannel(ringing);
        manager(context).createNotificationChannel(missed);
    }

    static NotificationManager manager(Context context) {
        return (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }
}
