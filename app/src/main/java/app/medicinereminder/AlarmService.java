package app.medicinereminder;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import java.io.IOException;
import java.util.List;

/** Plays the alarm for as long as any reminder is ringing. State lives in the database, not here. */
public final class AlarmService extends Service {
    private static final String TAG = "AlarmService";
    private static final long CHECK_MS = 5000;
    private static final long[] VIBRATION = {0, 700, 500};
    private static final AudioAttributes ALARM_AUDIO = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

    private static boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private PowerManager.WakeLock wakeLock;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    private final Runnable checkExpired = new Runnable() {
        @Override
        public void run() {
            handler.postDelayed(this, CHECK_MS);
            long now = System.currentTimeMillis();
            for (Reminder r : Store.get(AlarmService.this).ringing()) {
                if (now - r.ringingAt >= Reminder.RING_LIMIT_MS) {
                    Alarms.sync(AlarmService.this);
                    return;
                }
            }
        }
    };

    static boolean isRunning() {
        return running;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "medicinereminder:ringing");
        wakeLock.acquire(60 * 60 * 1000);
        // startForeground is required within seconds of a foreground start, even if there is nothing to ring.
        showForeground(Store.get(this).ringing());
        startSound();
        startVibration();
        Alarms.addListener(refresh);
        handler.postDelayed(checkExpired, CHECK_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        refresh();
        return START_STICKY;
    }

    private void refresh() {
        List<Reminder> ringing = Store.get(this).ringing();
        if (ringing.isEmpty()) {
            // Cleared here, not only in onDestroy: a reminder that comes due in between must be
            // able to start the service again.
            running = false;
            Alarms.removeListener(refresh);
            stopSelf();
        } else {
            showForeground(ringing);
        }
    }

    private void showForeground(List<Reminder> ringing) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Notifications.RINGING_ID, Notifications.ringing(this, ringing),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(Notifications.RINGING_ID, Notifications.ringing(this, ringing));
            }
        } catch (IllegalStateException e) {
            // Only possible when the system restarts us in the background after killing the app.
            Log.e(TAG, "Not allowed to run in the foreground", e);
            for (Reminder r : ringing) Notifications.showDue(this, r);
        }
    }

    private void startSound() {
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (!play(uri)) play(null);
    }

    /** @param uri sound to loop, or null for the one bundled with the app. */
    private boolean play(final Uri uri) {
        releasePlayer();
        player = new MediaPlayer();
        try {
            if (uri != null) {
                player.setDataSource(this, uri);
            } else {
                AssetFileDescriptor fd = getResources().openRawResourceFd(R.raw.alarm);
                try {
                    player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                } finally {
                    fd.close();
                }
            }
            player.setAudioAttributes(ALARM_AUDIO);
            player.setLooping(true);
            AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (audio.getMode() == AudioManager.MODE_IN_CALL
                    || audio.getMode() == AudioManager.MODE_IN_COMMUNICATION) {
                player.setVolume(0.15f, 0.15f); // the phone is at someone's ear
            }
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Log.w(TAG, "Playback error " + what + "/" + extra);
                    if (uri != null) play(null);
                    return true;
                }
            });
            player.prepare();
            player.start();
            return true;
        } catch (IOException | RuntimeException e) {
            // E.g. the alarm sound is set to none, was deleted, or is locked until first unlock.
            Log.w(TAG, "Cannot play " + uri, e);
            releasePlayer();
            return false;
        }
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    @SuppressWarnings("deprecation")
    private void startVibration() {
        Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION, 0), ALARM_AUDIO);
        } else {
            vibrator.vibrate(VIBRATION, 0, ALARM_AUDIO);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        Alarms.removeListener(refresh);
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator != null) vibrator.cancel();
        if (wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }
}
