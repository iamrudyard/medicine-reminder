package app.medicinereminder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** The outcome of one scheduled dose. */
final class Dose {
    static final String TAKEN = "Taken";
    static final String MISSED = "Missed";

    /** Unique across phones and reinstalls: install code, reminder, local date and time. */
    String id;
    long reminderId;
    long due;
    /** Time zone the dose was scheduled in, so its recorded local time never shifts. */
    String zone;
    String name;
    String dosage;
    String status;
    long takenAt;
    int snoozes;
    /** Raised on every change; compared with the last uploaded revision. */
    int rev;

    static String makeId(String install, long reminderId, long due, String zone) {
        return install + "-" + reminderId + "-" + format("yyyyMMdd-HHmm", due, zone);
    }

    String date() {
        return format("yyyy-MM-dd", due, zone);
    }

    String time() {
        return format("HH:mm", due, zone);
    }

    String takenTime() {
        return takenAt == 0 ? "" : format("yyyy-MM-dd HH:mm", takenAt, zone);
    }

    long minutesLate() {
        return Math.max(0, (takenAt - due) / 60000);
    }

    private static String format(String pattern, long at, String zone) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(zone));
        return f.format(new Date(at));
    }
}
