package app.medicinereminder;

import java.util.List;
import java.util.TimeZone;

/** One medicine at one time of day, plus the state of its alarm. All timestamps are epoch ms; 0 means none. */
final class Reminder {
    static final int EVENT_NONE = 0;
    static final int EVENT_TAKEN = 1;
    static final int EVENT_MISSED = 2;

    static final long RING_LIMIT_MS = 10 * 60 * 1000;
    static final long SNOOZE_MS = 10 * 60 * 1000;
    /** How far back missed doses are recorded after the phone was off. */
    static final long CATCH_UP_MS = 7L * 24 * 60 * 60 * 1000;

    long id;
    String name = "";
    String dosage = "";
    int hour = 8;
    int minute = 0;
    int days = Schedule.EVERY_DAY;
    boolean enabled = true;

    /** Next regular ring. */
    long nextAt;
    long snoozeUntil;
    /** When the current ringing started. */
    long ringingAt;
    /** Scheduled time of the most recent ring. */
    long lastDue;
    /** Snoozes of the current dose. */
    int snoozes;
    int lastEvent = EVENT_NONE;
    long lastEventAt;

    boolean isRinging() {
        return ringingAt > 0;
    }

    /** The next moment this reminder needs attention: the earlier of the snooze and the regular time. */
    long trigger() {
        if (snoozeUntil > 0 && nextAt > 0) return Math.min(snoozeUntil, nextAt);
        return Math.max(snoozeUntil, nextAt);
    }

    void computeNext(long now, TimeZone zone) {
        nextAt = enabled
                ? Schedule.next(Schedule.searchFrom(now, lastDue), zone, hour, minute, days)
                : 0;
    }

    /**
     * Brings the state up to date with the clock.
     * @param missed receives the scheduled time of every dose found to be missed.
     */
    void advance(long now, TimeZone zone, List<Long> missed) {
        long due = trigger();
        if (isRinging()) {
            if (now - ringingAt >= RING_LIMIT_MS || now < ringingAt - RING_LIMIT_MS) {
                miss(missed);
                catchUp(now, zone, missed);
            }
        } else if (due > 0 && due <= now) {
            // A snoozed dose keeps its original due time.
            if (due == nextAt) startDose(due);
            snoozeUntil = 0;
            if (days == Schedule.ONCE) enabled = false;
            if (now - due < RING_LIMIT_MS) {
                ringingAt = now;
            } else {
                miss(missed);
                catchUp(now, zone, missed);
            }
        }
        computeNext(now, zone);
    }

    private void startDose(long due) {
        lastDue = due;
        snoozes = 0;
        lastEvent = EVENT_NONE;
    }

    /** Walks through later doses that also came due while the app could not run. */
    private void catchUp(long now, TimeZone zone, List<Long> missed) {
        if (!enabled || days == Schedule.ONCE) return;
        long from = Math.max(lastDue, now - CATCH_UP_MS);
        for (long due; (due = Schedule.next(from, zone, hour, minute, days)) <= now; from = due) {
            startDose(due);
            if (now - due < RING_LIMIT_MS) {
                ringingAt = now;
            } else {
                miss(missed);
            }
        }
    }

    private void miss(List<Long> missed) {
        missed.add(lastDue);
        ringingAt = 0;
        lastEvent = EVENT_MISSED;
        lastEventAt = lastDue;
    }

    void take(long now) {
        ringingAt = 0;
        snoozeUntil = 0;
        lastEvent = EVENT_TAKEN;
        lastEventAt = now;
    }

    void snooze(long now) {
        ringingAt = 0;
        snoozeUntil = now + SNOOZE_MS;
        snoozes++;
    }

    /** Whether a dose has come due and is neither taken nor missed yet. */
    boolean isPending() {
        return isRinging() || snoozeUntil > 0;
    }

    void clearPending() {
        ringingAt = 0;
        snoozeUntil = 0;
    }
}
