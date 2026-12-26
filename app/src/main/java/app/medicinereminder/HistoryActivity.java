package app.medicinereminder;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Recent doses, newest first. */
public final class HistoryActivity extends Activity {
    private static final int LIMIT = 300;

    private List<Dose> doses = new ArrayList<>();
    private final Adapter adapter = new Adapter();

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_history);
        ListView list = (ListView) findViewById(R.id.list);
        list.setEmptyView(findViewById(R.id.empty));
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Dose d = doses.get(position);
                if (d.status.equals(Dose.MISSED)) correct(d);
            }
        });
        findViewById(R.id.sheet).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(HistoryActivity.this, SheetActivity.class));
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
        doses = Store.get(this).recentDoses(LIMIT);
        adapter.notifyDataSetChanged();
        ((TextView) findViewById(R.id.sheet_status)).setText(SheetActivity.status(this));
    }

    private void correct(final Dose d) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.correct_title, d.name))
                .setMessage(getString(R.string.correct_text, Format.when(this, d.due)))
                .setPositiveButton(R.string.took_on_time, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Alarms.correct(HistoryActivity.this, d, d.due);
                    }
                })
                .setNegativeButton(R.string.taking_now, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Alarms.correct(HistoryActivity.this, d, System.currentTimeMillis());
                    }
                })
                .setNeutralButton(R.string.cancel, null)
                .show();
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return doses.size();
        }

        @Override
        public Dose getItem(int position) {
            return doses.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View row, ViewGroup parent) {
            if (row == null) row = getLayoutInflater().inflate(R.layout.row_dose, parent, false);
            Dose d = getItem(position);
            boolean missed = d.status.equals(Dose.MISSED);
            ((TextView) row.findViewById(R.id.name)).setText(d.name);
            ((TextView) row.findViewById(R.id.dosage)).setText(getString(R.string.dosage_and_days,
                    d.dosage, Format.when(HistoryActivity.this, d.due)));
            TextView status = (TextView) row.findViewById(R.id.status);
            status.setText(missed ? getString(R.string.status_missed)
                    : getString(R.string.taken_at_short, Format.when(HistoryActivity.this, d.takenAt)));
            status.setTextColor(getColor(missed ? R.color.alert : R.color.primary));
            return row;
        }
    }
}
