package app.medicinereminder;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.CompoundButton;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** The list of reminders. */
public final class MainActivity extends Activity {
    private static final String POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS";

    private List<Reminder> reminders = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private TextView next;
    private View warning;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        next = (TextView) findViewById(R.id.next);
        warning = findViewById(R.id.warning);
        ListView list = (ListView) findViewById(R.id.list);
        list.setEmptyView(findViewById(R.id.empty));
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                EditActivity.open(MainActivity.this, id);
            }
        });
        findViewById(R.id.history).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, HistoryActivity.class));
            }
        });
        findViewById(R.id.add).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                EditActivity.open(MainActivity.this, 0);
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        Alarms.addListener(refresh);
        // Also catches up if the phone maker's battery manager had stopped the app.
        Alarms.sync(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showWarning();
        askForNotifications();
    }

    @Override
    protected void onStop() {
        Alarms.removeListener(refresh);
        super.onStop();
    }

    private void refresh() {
        reminders = Store.get(this).all();
        adapter.notifyDataSetChanged();
        showNext();
        showWarning();
    }

    private void showNext() {
        Reminder ringing = null;
        Reminder soonest = null;
        for (Reminder r : reminders) {
            if (r.isRinging() && ringing == null) ringing = r;
            if (r.trigger() > 0 && (soonest == null || r.trigger() < soonest.trigger())) soonest = r;
        }
        next.setOnClickListener(null);
        next.setClickable(false);
        if (ringing != null) {
            next.setText(getString(R.string.ringing_now, ringing.name));
            next.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(MainActivity.this, AlarmActivity.class));
                }
            });
        } else if (soonest != null) {
            next.setText(getString(R.string.next_dose, soonest.name, Format.when(this, soonest.trigger())));
        } else {
            next.setText(R.string.no_alarms);
        }
        next.setVisibility(reminders.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Asked once, after the first reminder exists, when the reason is obvious. */
    private void askForNotifications() {
        if (Build.VERSION.SDK_INT < 33 || reminders.isEmpty()
                || checkSelfPermission(POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        if (prefs.getBoolean("asked", false)) return;
        prefs.edit().putBoolean("asked", true).apply();
        requestPermissions(new String[] {POST_NOTIFICATIONS}, 1);
    }

    /** Shows the most important setting, if any, that would stop an alarm from being noticed. */
    private void showWarning() {
        int message = 0;
        Intent fix = null;
        Uri self = Uri.parse("package:" + getPackageName());
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (reminders.isEmpty()) {
            warning.setVisibility(View.GONE);
            return;
        }
        if (!Alarms.canBeExact(this)) {
            message = R.string.warn_exact;
            fix = new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", self);
        } else if (!Notifications.manager(this).areNotificationsEnabled()) {
            message = R.string.warn_notifications;
            fix = new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                    .putExtra("android.provider.extra.APP_PACKAGE", getPackageName())
                    .putExtra("app_package", getPackageName())
                    .putExtra("app_uid", getApplicationInfo().uid);
        } else if (Build.VERSION.SDK_INT >= 34 && !Notifications.manager(this).canUseFullScreenIntent()) {
            message = R.string.warn_full_screen;
            fix = new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", self);
        } else if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            message = R.string.warn_volume;
            fix = new Intent(Settings.ACTION_SOUND_SETTINGS);
        } else if (SheetSync.problem(this) != null) {
            message = R.string.warn_sheet;
            fix = new Intent(this, SheetActivity.class);
        }
        warning.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message == 0) return;
        ((TextView) findViewById(R.id.warning_text)).setText(message);
        ((TextView) findViewById(R.id.warning_fix)).setText(
                message == R.string.warn_sheet ? R.string.fix_sheet : R.string.fix);
        final Intent target = fix;
        findViewById(R.id.warning_fix).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(target);
                } catch (ActivityNotFoundException e) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
        });
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return reminders.size();
        }

        @Override
        public Reminder getItem(int position) {
            return reminders.get(position);
        }

        @Override
        public long getItemId(int position) {
            return reminders.get(position).id;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public View getView(int position, View row, ViewGroup parent) {
            if (row == null) row = getLayoutInflater().inflate(R.layout.row_reminder, parent, false);
            Context context = MainActivity.this;
            final Reminder r = getItem(position);
            ((TextView) row.findViewById(R.id.time)).setText(Format.time(context, r.hour, r.minute));
            ((TextView) row.findViewById(R.id.name)).setText(r.name);
            ((TextView) row.findViewById(R.id.dosage)).setText(
                    getString(R.string.dosage_and_days, r.dosage, Format.days(context, r.days)));

            TextView status = (TextView) row.findViewById(R.id.status);
            status.setVisibility(View.VISIBLE);
            status.setTextColor(getColor(R.color.muted));
            if (r.isRinging()) {
                status.setText(R.string.ringing_status);
                status.setTextColor(getColor(R.color.alert));
            } else if (r.snoozeUntil > 0) {
                status.setText(getString(R.string.snoozed_until, Format.when(context, r.snoozeUntil)));
            } else if (r.lastEvent == Reminder.EVENT_TAKEN) {
                status.setText(getString(R.string.taken_at, Format.when(context, r.lastEventAt)));
            } else if (r.lastEvent == Reminder.EVENT_MISSED) {
                status.setText(getString(R.string.missed_at, Format.when(context, r.lastEventAt)));
                status.setTextColor(getColor(R.color.alert));
            } else {
                status.setVisibility(View.GONE);
            }

            Switch toggle = (Switch) row.findViewById(R.id.enabled);
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(r.enabled);
            toggle.setContentDescription(getString(R.string.alarm_for, r.name));
            toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton button, boolean on) {
                    r.enabled = on;
                    if (!on) Alarms.abandonPending(MainActivity.this, r);
                    Alarms.save(MainActivity.this, r);
                }
            });
            return row;
        }
    }
}
