package app.medicinereminder;

import java.util.Calendar;
import java.util.TimeZone;

/** Pure date arithmetic: when does a reminder ring next? No Android dependencies, so it is unit-testable. */
final class Schedule {
    /** Bit 0 is Monday, bit 6 is Sunday. */
    static final int EVERY_DAY = 0x7F;
    static final int ONCE = 0;

    private static final long HOUR_MS = 60L * 60 * 1000;

    private Schedule() {}

    /** First matching wall-clock time strictly after {@code after}. ONCE means the next time the clock shows it. */
    static long next(long after, TimeZone zone, int hour, int minute, int days) {
        for (int d = 0; d <= 7; d++) {
            Calendar c = Calendar.getInstance(zone);
            c.setTimeInMillis(after);
            c.add(Calendar.DATE, d);
            c.set(Calendar.HOUR_OF_DAY, hour);
            c.set(Calendar.MINUTE, minute);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            int bit = 1 << ((c.get(Calendar.DAY_OF_WEEK) + 5) % 7);
            if (c.getTimeInMillis() > after && (days == ONCE || (days & bit) != 0)) {
                return c.getTimeInMillis();
            }
        }
        throw new IllegalArgumentException("Invalid days mask: " + days);
    }

    /**
     * Point from which to look for the next ring. A small backwards clock correction just after an
     * alarm must not make the same dose ring twice.
     */
    static long searchFrom(long now, long lastDue) {
        return lastDue > now && lastDue - now < HOUR_MS ? lastDue : now;
    }
}
