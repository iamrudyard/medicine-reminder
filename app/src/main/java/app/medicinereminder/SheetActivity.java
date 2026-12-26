package app.medicinereminder;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

/** Connects the app to the user's own Google Sheet. */
public final class SheetActivity extends Activity {
    private EditText url;
    private EditText key;
    private TextView status;
    private View connect;
    private View disconnect;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_sheet);
        url = (EditText) findViewById(R.id.url);
        key = (EditText) findViewById(R.id.key);
        status = (TextView) findViewById(R.id.status);
        connect = findViewById(R.id.connect);
        disconnect = findViewById(R.id.disconnect);
        if (state == null) {
            url.setText(SheetSync.url(this));
            key.setText(SheetSync.key(this));
        }
        connect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                connect();
            }
        });
        disconnect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SheetSync.disconnect(SheetActivity.this);
                url.setText("");
                key.setText("");
                showStatus();
            }
        });
        showStatus();
    }

    private void showStatus() {
        status.setText(status(this));
        disconnect.setVisibility(SheetSync.isConnected(this) ? View.VISIBLE : View.GONE);
    }

    private void connect() {
        final String newUrl = url.getText().toString().trim();
        final String newKey = key.getText().toString().trim();
        if (newKey.isEmpty()) {
            key.setError(getString(R.string.key_missing));
            key.requestFocus();
        }
        if (!SheetClient.isValidUrl(newUrl)) {
            url.setError(getString(R.string.url_wrong));
            url.requestFocus();
            return;
        }
        if (newKey.isEmpty()) return;
        connect.setEnabled(false);
        disconnect.setEnabled(false);
        status.setText(R.string.connecting);
        SheetSync.test(newUrl, newKey, new SheetSync.Callback() {
            @Override
            public void done(SheetClient.Result result) {
                if (isDestroyed()) return;
                connect.setEnabled(true);
                disconnect.setEnabled(true);
                if (result == SheetClient.Result.OK) {
                    SheetSync.connect(SheetActivity.this, newUrl, newKey);
                    showStatus();
                } else {
                    status.setText(getString(R.string.not_saved, getString(explain(result))));
                }
            }
        });
    }

    static String status(Context context) {
        if (!SheetSync.isConnected(context)) return context.getString(R.string.sheet_off);
        SheetClient.Result problem = SheetSync.problem(context);
        if (problem != null) return context.getString(explain(problem));
        int waiting = Store.get(context).unsentCount();
        return waiting == 0 ? context.getString(R.string.sheet_ok)
                : context.getResources().getQuantityString(R.plurals.sheet_waiting, waiting, waiting);
    }

    static int explain(SheetClient.Result result) {
        switch (result) {
            case BAD_KEY: return R.string.sheet_bad_key;
            case NOT_SET_UP: return R.string.sheet_not_set_up;
            case NO_ACCESS: return R.string.sheet_no_access;
            case NOT_FOUND: return R.string.sheet_not_found;
            case BAD_HEADERS: return R.string.sheet_bad_headers;
            case REJECTED: return R.string.sheet_rejected;
            case BUSY: return R.string.sheet_busy;
            default: return R.string.sheet_offline;
        }
    }
}
