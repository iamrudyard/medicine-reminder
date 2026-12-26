package app.medicinereminder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

/** Plain-Java tests, runnable without a device: java -ea app.medicinereminder.ScheduleTest */
public final class ScheduleTest {
    private static final TimeZone SG = TimeZone.getTimeZone("Asia/Singapore");
    private static final TimeZone NY = TimeZone.getTimeZone("America/New_York");
    private static final long MIN = 60000;
    private static int checks;

    private static long at(TimeZone z, String s) throws Exception {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        f.setTimeZone(z);
        return f.parse(s).getTime();
    }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + " but was " + actual);
    }

    private static Reminder daily(long now, int h, int m, int days) {
        Reminder r = new Reminder();
        r.hour = h;
        r.minute = m;
        r.days = days;
        r.computeNext(now, SG);
        return r;
    }

    /** Advances and reports whether anything was missed. */
    private static boolean adv(Reminder r, long now, TimeZone z) {
        List<Long> missed = new ArrayList<>();
        r.advance(now, z, missed);
        return !missed.isEmpty();
    }

    public static void main(String[] a) throws Exception {
        // 2026-12-26 is a Saturday.
        long now = at(SG, "2026-12-26 10:51");
        eq(at(SG, "2026-12-26 20:00"), Schedule.next(now, SG, 20, 0, Schedule.EVERY_DAY));
        eq(at(SG, "2026-12-27 08:00"), Schedule.next(now, SG, 8, 0, Schedule.EVERY_DAY));
        eq(at(SG, "2026-12-27 10:51"), Schedule.next(now, SG, 10, 51, Schedule.EVERY_DAY)); // strictly after
        eq(at(SG, "2026-12-28 08:00"), Schedule.next(now, SG, 8, 0, 1));       // Monday only
        eq(at(SG, "2026-12-27 08:00"), Schedule.next(now, SG, 8, 0, 1 << 6)); // Sunday only
        eq(at(SG, "2027-01-02 08:00"), Schedule.next(now, SG, 8, 0, 1 << 5)); // Saturday, already past
        eq(at(SG, "2026-12-27 00:00"), Schedule.next(now, SG, 0, 0, Schedule.ONCE));
        eq(at(SG, "2027-01-01 00:05"), Schedule.next(at(SG, "2026-12-31 23:59"), SG, 0, 5, 127)); // new year
        // Daylight saving: 02:30 does not exist on 2026-03-08 in New York, so it rings an hour later.
        eq(at(NY, "2026-03-08 03:30"), Schedule.next(at(NY, "2026-03-08 01:00"), NY, 2, 30, 127));
        // Autumn: 01:30 occurs twice, and must ring only once.
        long first = Schedule.next(at(NY, "2026-11-01 00:10"), NY, 1, 30, 127);
        eq(at(NY, "2026-11-02 01:30"), Schedule.next(first, NY, 1, 30, 127) > first + 2 * 60 * MIN
                ? Schedule.next(first, NY, 1, 30, 127) : -1L);

        // Ring, then taken.
        Reminder r = daily(now, 20, 0, 127);
        long due = r.nextAt;
        eq(false, adv(r, due - 1, SG));
        eq(false, r.isRinging());
        eq(false, adv(r, due + 50, SG));
        eq(true, r.isRinging());
        eq(at(SG, "2026-12-27 20:00"), r.nextAt);
        eq(false, adv(r, due + 60, SG)); // repeated sync does not restart it
        eq(due + 50, r.ringingAt);
        r.take(due + MIN);
        eq(false, r.isRinging());
        eq(Reminder.EVENT_TAKEN, r.lastEvent);

        // The clock being corrected backwards just after ringing does not ring the same dose twice.
        adv(r, due - 2000, SG);
        eq(at(SG, "2026-12-27 20:00"), r.nextAt);

        // Snooze rings again in 10 minutes, and an ignored alarm is missed at its original time.
        r = daily(now, 20, 0, 127);
        adv(r, due, SG);
        r.snooze(due + MIN);
        r.computeNext(due + MIN, SG);
        eq(due + 11 * MIN, r.trigger());
        adv(r, due + 11 * MIN, SG);
        eq(true, r.isRinging());
        eq(0L, r.snoozeUntil);
        eq(true, adv(r, due + 21 * MIN, SG));
        eq(Reminder.EVENT_MISSED, r.lastEvent);
        eq(due, r.lastEventAt);

        // Phone off at the due time: rings if only just late, otherwise reported as missed once.
        r = daily(now, 20, 0, 127);
        adv(r, due + 5 * MIN, SG);
        eq(true, r.isRinging());
        r = daily(now, 20, 0, 127);
        eq(true, adv(r, due + 60 * MIN, SG));
        eq(false, r.isRinging());
        eq(false, adv(r, due + 61 * MIN, SG));

        // One-time reminder: turns itself off, but a snooze still rings.
        r = daily(now, 20, 0, Schedule.ONCE);
        adv(r, due, SG);
        eq(false, r.enabled);
        eq(0L, r.nextAt);
        r.snooze(due);
        eq(due + 10 * MIN, r.trigger());
        adv(r, due + 10 * MIN, SG);
        eq(true, r.isRinging());
        r.take(due + 11 * MIN);
        adv(r, due + 12 * MIN, SG);
        eq(0L, r.trigger());

        // Travelling: the reminder follows local wall-clock time.
        r = daily(now, 20, 0, 127);
        adv(r, now, NY);
        eq(at(NY, "2026-12-26 20:00"), r.nextAt);

        // Phone off for days: every missed dose is reported, and one that is just due still rings.
        r = daily(now, 20, 0, 127);
        List<Long> missed = new ArrayList<>();
        r.advance(due + 2 * 24 * 60 * MIN + MIN, SG, missed);
        eq(Arrays.asList(due, due + 24 * 60 * MIN), missed);
        eq(true, r.isRinging());
        eq(due + 2 * 24 * 60 * MIN, r.lastDue);
        // Off for months: only the last week is filled in.
        r = daily(now, 20, 0, 127);
        missed.clear();
        r.advance(due + 90 * 24 * 60 * MIN + 60 * MIN, SG, missed);
        eq(8, missed.size());

        // Snoozes are counted per dose.
        r = daily(now, 20, 0, 127);
        adv(r, due, SG);
        r.snooze(due);
        adv(r, due + 10 * MIN, SG);
        r.snooze(due + 10 * MIN);
        eq(2, r.snoozes);
        adv(r, due + 20 * MIN, SG);
        r.take(due + 21 * MIN);
        adv(r, r.nextAt == 0 ? due + 24 * 60 * MIN : r.nextAt, SG);
        eq(0, r.snoozes);
        System.out.println("OK, " + checks + " checks");
    }
}
