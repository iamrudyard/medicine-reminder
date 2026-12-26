package app.medicinereminder;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import android.widget.ToggleButton;
import java.util.Calendar;

/** Adds or changes one reminder. */
public final class EditActivity extends Activity {
    private static final String EXTRA_ID = "id";

    private long id;
    private int hour;
    private int minute;
    private int days;
    private EditText name;
    private EditText dosage;
    private Button time;
    private TextView daysSummary;

    static void open(Context context, long id) {
        context.startActivity(new Intent(context, EditActivity.class).putExtra(EXTRA_ID, id));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_edit);
        name = (EditText) findViewById(R.id.name);
        dosage = (EditText) findViewById(R.id.dosage);
        time = (Button) findViewById(R.id.time);
        daysSummary = (TextView) findViewById(R.id.days_summary);

        id = getIntent().getLongExtra(EXTRA_ID, 0);
        Reminder existing = id == 0 ? null : Store.get(this).find(id);
        if (id != 0 && existing == null) {
            finish();
            return;
        }
        if (state != null) {
            hour = state.getInt("hour");
            minute = state.getInt("minute");
            days = state.getInt("days");
        } else if (existing != null) {
            name.setText(existing.name);
            dosage.setText(existing.dosage);
            hour = existing.hour;
            minute = existing.minute;
            days = existing.days;
        } else {
            Calendar now = Calendar.getInstance();
            hour = now.get(Calendar.HOUR_OF_DAY);
            minute = now.get(Calendar.MINUTE);
            days = Schedule.EVERY_DAY;
        }

        ((TextView) findViewById(R.id.title)).setText(id == 0 ? R.string.add_title : R.string.edit_title);
        time.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime();
            }
        });
        findViewById(R.id.save).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        findViewById(R.id.cancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        View delete = findViewById(R.id.delete);
        delete.setVisibility(id == 0 ? View.GONE : View.VISIBLE);
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDelete();
            }
        });
        addDayButtons();
        showTimeAndDays();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("hour", hour);
        state.putInt("minute", minute);
        state.putInt("days", days);
    }

    private void addDayButtons() {
        LinearLayout row = (LinearLayout) findViewById(R.id.days);
        for (int i = 0; i < 7; i++) {
            final int bit = 1 << i;
            ToggleButton b = (ToggleButton) getLayoutInflater().inflate(R.layout.day_button, row, false);
            b.setTextOn(Format.shortDay(i));
            b.setTextOff(Format.shortDay(i));
            b.setContentDescription(Format.longDay(i));
            b.setChecked((days & bit) != 0);
            b.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton button, boolean on) {
                    days = on ? days | bit : days & ~bit;
                    showTimeAndDays();
                }
            });
            row.addView(b);
        }
    }

    private void showTimeAndDays() {
        time.setText(Format.time(this, hour, minute));
        daysSummary.setText(days == Schedule.ONCE
                ? getString(R.string.once_explained) : Format.days(this, days));
    }

    private void pickTime() {
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int h, int m) {
                hour = h;
                minute = m;
                showTimeAndDays();
            }
        }, hour, minute, DateFormat.is24HourFormat(this)).show();
    }

    private void save() {
        String newName = name.getText().toString().trim();
        String newDosage = dosage.getText().toString().trim();
        if (newDosage.isEmpty()) {
            dosage.setError(getString(R.string.dosage_missing));
            dosage.requestFocus();
        }
        if (newName.isEmpty()) {
            name.setError(getString(R.string.name_missing));
            name.requestFocus();
        }
        if (newName.isEmpty() || newDosage.isEmpty()) return;

        // Re-read: the alarm may have rung while this screen was open.
        Reminder r = id == 0 ? new Reminder() : Store.get(this).find(id);
        if (r == null) {
            finish();
            return;
        }
        boolean rescheduled = r.hour != hour || r.minute != minute || r.days != days;
        // Before the new name is set, so the history keeps what the dose was at the time.
        if (rescheduled && r.id != 0) Alarms.abandonPending(this, r);
        r.name = newName;
        r.dosage = newDosage;
        r.hour = hour;
        r.minute = minute;
        r.days = days;
        if (rescheduled) {
            r.enabled = true;
        }
        Alarms.save(this, r);
        String message = r.trigger() == 0 ? getString(R.string.saved_off)
                : getString(R.string.saved, Format.when(this, r.trigger()));
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.delete_question, name.getText().toString().trim()))
                .setMessage(R.string.delete_explained)
                .setNegativeButton(R.string.keep, null)
                .setPositiveButton(R.string.delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Alarms.delete(EditActivity.this, id);
                        finish();
                    }
                })
                .show();
    }
}
