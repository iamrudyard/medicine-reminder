package app.medicinereminder;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import java.util.List;

/** The full-screen alarm, also shown over the lock screen. Handles one medicine at a time. */
public final class AlarmActivity extends Activity {
    private long currentId;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_alarm);
        findViewById(R.id.taken).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Alarms.taken(AlarmActivity.this, currentId);
            }
        });
        findViewById(R.id.snooze).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Alarms.snooze(AlarmActivity.this, currentId);
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        Alarms.addListener(refresh);
        refresh();
    }

    @Override
    protected void onStop() {
        Alarms.removeListener(refresh);
        super.onStop();
    }

    private void refresh() {
        List<Reminder> ringing = Store.get(this).ringing();
        if (ringing.isEmpty()) {
            finish();
            return;
        }
        Reminder r = ringing.get(0);
        currentId = r.id;
        ((TextView) findViewById(R.id.time)).setText(Format.time(this, r.hour, r.minute));
        ((TextView) findViewById(R.id.name)).setText(r.name);
        ((TextView) findViewById(R.id.dosage)).setText(r.dosage);
        TextView more = (TextView) findViewById(R.id.more);
        int others = ringing.size() - 1;
        more.setVisibility(others == 0 ? View.GONE : View.VISIBLE);
        more.setText(getResources().getQuantityString(R.plurals.more_due, others, others));
    }
}
