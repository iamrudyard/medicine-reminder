package app.medicinereminder;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Copies dose history to Google Sheets when there is a network. The phone's database stays the
 * original: an upload failure can delay a row but never lose one or affect an alarm.
 */
public final class SheetSync extends JobService {
    private static final int JOB_ID = 1;
    private static final int BATCH = 50;
    /** One thread, so an older version of a dose can never overwrite a newer one. */
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();

    /** Kept out of device-protected storage: the key is only readable once the phone is unlocked. */
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("sheet", MODE_PRIVATE);
    }

    static String url(Context context) {
        return prefs(context).getString("url", "");
    }

    static String key(Context context) {
        return prefs(context).getString("key", "");
    }

    static boolean isConnected(Context context) {
        return !url(context).isEmpty();
    }

    /** The last upload problem that needs the user's attention, or null. */
    static SheetClient.Result problem(Context context) {
        String name = prefs(context).getString("problem", "");
        return name.isEmpty() ? null : SheetClient.Result.valueOf(name);
    }

    static void connect(Context context, String url, String key) {
        // Another sheet gets the full history; known doses are only updated, never duplicated.
        if (!url.equals(url(context))) Store.get(context).markAllUnsent();
        prefs(context).edit().putString("url", url).putString("key", key).remove("problem").apply();
        request(context);
    }

    static void disconnect(Context context) {
        prefs(context).edit().clear().apply();
        ((JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB_ID);
    }

    /** Schedules an upload if there is anything to send. */
    static void request(Context context) {
        // After a restart, before the first unlock: BOOT_COMPLETED brings us back here later.
        UserManager users = (UserManager) context.getSystemService(Context.USER_SERVICE);
        if (!users.isUserUnlocked() || !isConnected(context)) return;
        if (Store.get(context).unsentCount() == 0) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, SheetSync.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(30000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setPersisted(true)
                .build();
        ((JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(job);
    }

    /** Checks a connection off the main thread and reports back on it. */
    static void test(final String url, final String key, final Callback callback) {
        final Handler main = new Handler(Looper.getMainLooper());
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final SheetClient.Result result =
                        SheetClient.send(url, key, java.util.Collections.<Dose>emptyList());
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.done(result);
                    }
                });
            }
        });
    }

    interface Callback {
        void done(SheetClient.Result result);
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context context = getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final SheetClient.Result result = upload(context);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        jobFinished(params, result.retry);
                        Alarms.changed();
                    }
                });
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true; // try again; sending a dose twice only updates its row
    }

    private static SheetClient.Result upload(Context context) {
        Store store = Store.get(context);
        while (true) {
            String url = url(context);
            List<Dose> doses = store.unsent(BATCH);
            if (url.isEmpty() || doses.isEmpty()) return SheetClient.Result.OK;
            SheetClient.Result result = SheetClient.send(url, key(context), doses);
            if (!url.equals(url(context))) continue; // changed or disconnected meanwhile
            prefs(context).edit()
                    .putString("problem", result == SheetClient.Result.OK || result.retry ? "" : result.name())
                    .apply();
            if (result != SheetClient.Result.OK) return result;
            for (Dose d : doses) store.markSent(d);
        }
    }
}
