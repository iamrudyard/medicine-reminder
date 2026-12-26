package app.medicinereminder;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * Reminder storage. Kept in device-protected storage so alarms still ring after an overnight
 * restart, before the phone has been unlocked for the first time.
 */
final class Store extends SQLiteOpenHelper {
    private static final String TABLE = "reminders";
    private static Store instance;
    private final String install;

    private Store(Context context) {
        super(context, "reminders.db", null, 2);
        SharedPreferences prefs = context.getSharedPreferences("install", Context.MODE_PRIVATE);
        String code = prefs.getString("code", null);
        if (code == null) {
            // 5 characters, so dose IDs from another phone or a reinstall never collide.
            code = Integer.toString(36 * 36 * 36 * 36 + new SecureRandom().nextInt(35 * 36 * 36 * 36 * 36), 36);
            prefs.edit().putString("code", code).commit();
        }
        install = code;
    }

    static synchronized Store get(Context context) {
        if (instance == null) {
            instance = new Store(context.getApplicationContext().createDeviceProtectedStorageContext());
        }
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "dosage TEXT NOT NULL,"
                + "hour INTEGER NOT NULL CHECK (hour BETWEEN 0 AND 23),"
                + "minute INTEGER NOT NULL CHECK (minute BETWEEN 0 AND 59),"
                + "days INTEGER NOT NULL CHECK (days BETWEEN 0 AND 127),"
                + "enabled INTEGER NOT NULL,"
                + "next_at INTEGER NOT NULL,"
                + "snooze_until INTEGER NOT NULL,"
                + "ringing_at INTEGER NOT NULL,"
                + "last_due INTEGER NOT NULL,"
                + "last_event INTEGER NOT NULL,"
                + "last_event_at INTEGER NOT NULL)");
        onUpgrade(db, 1, 2);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Add migrations here; never drop a table. A new database runs through them too.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN snoozes INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE TABLE doses ("
                    + "id TEXT PRIMARY KEY,"
                    + "reminder_id INTEGER NOT NULL,"
                    + "due INTEGER NOT NULL,"
                    + "zone TEXT NOT NULL,"
                    + "name TEXT NOT NULL,"
                    + "dosage TEXT NOT NULL,"
                    + "status TEXT NOT NULL CHECK (status IN ('Taken', 'Missed')),"
                    + "taken_at INTEGER NOT NULL,"
                    + "snoozes INTEGER NOT NULL,"
                    + "rev INTEGER NOT NULL,"
                    + "sent_rev INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX doses_due ON doses (due)");
        }
    }

    List<Reminder> all() {
        return query(null, null);
    }

    /** Reminders ringing now, oldest first. */
    List<Reminder> ringing() {
        List<Reminder> result = new ArrayList<>();
        for (Reminder r : query("ringing_at > 0", "ringing_at, id")) result.add(r);
        return result;
    }

    Reminder find(long id) {
        List<Reminder> found = query("id = " + id, null);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Reminder> query(String where, String order) {
        List<Reminder> result = new ArrayList<>();
        Cursor c = getReadableDatabase().query(TABLE,
                new String[] {"id", "name", "dosage", "hour", "minute", "days", "enabled", "next_at",
                        "snooze_until", "ringing_at", "last_due", "last_event", "last_event_at",
                        "snoozes"},
                where, null, null, null,
                order != null ? order : "hour, minute, name COLLATE NOCASE, id");
        try {
            while (c.moveToNext()) {
                Reminder r = new Reminder();
                r.id = c.getLong(0);
                r.name = c.getString(1);
                r.dosage = c.getString(2);
                r.hour = c.getInt(3);
                r.minute = c.getInt(4);
                r.days = c.getInt(5);
                r.enabled = c.getInt(6) != 0;
                r.nextAt = c.getLong(7);
                r.snoozeUntil = c.getLong(8);
                r.ringingAt = c.getLong(9);
                r.lastDue = c.getLong(10);
                r.lastEvent = c.getInt(11);
                r.lastEventAt = c.getLong(12);
                r.snoozes = c.getInt(13);
                result.add(r);
            }
        } finally {
            c.close();
        }
        return result;
    }

    void save(Reminder r) {
        ContentValues v = new ContentValues();
        v.put("name", r.name);
        v.put("dosage", r.dosage);
        v.put("hour", r.hour);
        v.put("minute", r.minute);
        v.put("days", r.days);
        v.put("enabled", r.enabled ? 1 : 0);
        v.put("next_at", r.nextAt);
        v.put("snooze_until", r.snoozeUntil);
        v.put("ringing_at", r.ringingAt);
        v.put("last_due", r.lastDue);
        v.put("snoozes", r.snoozes);
        v.put("last_event", r.lastEvent);
        v.put("last_event_at", r.lastEventAt);
        if (r.id == 0) {
            r.id = getWritableDatabase().insertOrThrow(TABLE, null, v);
        } else {
            getWritableDatabase().update(TABLE, v, "id = " + r.id, null);
        }
    }

    /** Removes a reminder. Its dose history stays. */
    void delete(long id) {
        getWritableDatabase().delete(TABLE, "id = " + id, null);
    }

    /** Records the outcome of a reminder's dose. A missed dose can become taken, not the reverse. */
    void record(Reminder r, long due, String status, long takenAt) {
        String zone = TimeZone.getDefault().getID();
        ContentValues v = new ContentValues();
        v.put("id", Dose.makeId(install, r.id, due, zone));
        v.put("reminder_id", r.id);
        v.put("due", due);
        v.put("zone", zone);
        v.put("name", r.name);
        v.put("dosage", r.dosage);
        v.put("status", status);
        v.put("taken_at", takenAt);
        v.put("snoozes", due == r.lastDue ? r.snoozes : 0);
        v.put("rev", 1);
        v.put("sent_rev", 0);
        SQLiteDatabase db = getWritableDatabase();
        // Looked up by due time, not ID: the time zone may have changed since it was recorded.
        Cursor c = db.query("doses", new String[] {"id"},
                "reminder_id = " + r.id + " AND due = " + due, null, null, null, null);
        String known = null;
        try {
            if (c.moveToNext()) known = c.getString(0);
        } finally {
            c.close();
        }
        if (known == null) {
            db.insertWithOnConflict("doses", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        } else if (status.equals(Dose.TAKEN)) {
            setTaken(known, takenAt);
        }
    }

    void setTaken(String doseId, long takenAt) {
        getWritableDatabase().execSQL("UPDATE doses SET status = 'Taken', taken_at = ?, rev = rev + 1"
                + " WHERE id = ? AND status = 'Missed'", new Object[] {takenAt, doseId});
    }

    List<Dose> recentDoses(int limit) {
        return doses(null, "due DESC, name", limit);
    }

    List<Dose> unsent(int limit) {
        return doses("sent_rev < rev", "due, id", limit);
    }

    int unsentCount() {
        return (int) DatabaseUtils.queryNumEntries(getReadableDatabase(), "doses", "sent_rev < rev");
    }

    /** Stores the revision that was sent, so a change made during the upload is sent again. */
    void markSent(Dose d) {
        getWritableDatabase().execSQL("UPDATE doses SET sent_rev = ? WHERE id = ?",
                new Object[] {d.rev, d.id});
    }

    void markAllUnsent() {
        getWritableDatabase().execSQL("UPDATE doses SET sent_rev = 0");
    }

    private List<Dose> doses(String where, String order, int limit) {
        List<Dose> result = new ArrayList<>();
        Cursor c = getReadableDatabase().query("doses", new String[] {"id", "reminder_id", "due", "zone",
                "name", "dosage", "status", "taken_at", "snoozes", "rev"},
                where, null, null, null, order, String.valueOf(limit));
        try {
            while (c.moveToNext()) {
                Dose d = new Dose();
                d.id = c.getString(0);
                d.reminderId = c.getLong(1);
                d.due = c.getLong(2);
                d.zone = c.getString(3);
                d.name = c.getString(4);
                d.dosage = c.getString(5);
                d.status = c.getString(6);
                d.takenAt = c.getLong(7);
                d.snoozes = c.getInt(8);
                d.rev = c.getInt(9);
                result.add(d);
            }
        } finally {
            c.close();
        }
        return result;
    }
}
