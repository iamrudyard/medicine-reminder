package app.medicinereminder;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import java.text.DateFormatSymbols;
import java.util.Calendar;
import java.util.Date;

/** Text for times and days, following the phone's language and 12/24-hour setting. */
final class Format {
    private Format() {}

    static String time(Context context, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        return DateFormat.getTimeFormat(context).format(c.getTime());
    }

    /** "Today, 8:00 PM", "Tomorrow, 8:00 AM" or "Mon, Jan 5, 8:00 AM". */
    static String when(Context context, long at) {
        String time = DateFormat.getTimeFormat(context).format(new Date(at));
        String day;
        if (DateUtils.isToday(at)) {
            day = context.getString(R.string.today);
        } else if (DateUtils.isToday(at - DateUtils.DAY_IN_MILLIS)) {
            day = context.getString(R.string.tomorrow);
        } else if (DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS)) {
            day = context.getString(R.string.yesterday);
        } else {
            day = DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_WEEKDAY
                    | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL | DateUtils.FORMAT_NO_YEAR);
        }
        return context.getString(R.string.day_and_time, day, time);
    }

    static String days(Context context, int days) {
        if (days == Schedule.ONCE) return context.getString(R.string.once);
        if (days == Schedule.EVERY_DAY) return context.getString(R.string.every_day);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((days & (1 << i)) == 0) continue;
            if (s.length() > 0) s.append(", ");
            s.append(shortDay(i));
        }
        return s.toString();
    }

    /** @param index 0 is Monday. */
    static String shortDay(int index) {
        return DateFormatSymbols.getInstance().getShortWeekdays()[(index + 1) % 7 + 1];
    }

    static String longDay(int index) {
        return DateFormatSymbols.getInstance().getWeekdays()[(index + 1) % 7 + 1];
    }
}
