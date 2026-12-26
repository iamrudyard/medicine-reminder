package app.medicinereminder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Talks to the Apps Script web app. Blocking; never call it on the main thread. */
final class SheetClient {
    enum Result {
        OK(false), OFFLINE(true), BUSY(true), BAD_KEY(false), NOT_SET_UP(false),
        NO_ACCESS(false), NOT_FOUND(false), BAD_HEADERS(false), REJECTED(false);

        /** Whether trying again later, unchanged, can help. */
        final boolean retry;

        Result(boolean retry) {
            this.retry = retry;
        }
    }

    private static final Pattern URL_PATTERN = Pattern.compile(
            "https://script\\.google\\.com/(a/)?macros/([^/]+/)?s/[A-Za-z0-9_-]+/exec");
    private static final int MAX_RESPONSE = 64 * 1024;

    private SheetClient() {}

    static boolean isValidUrl(String url) {
        return URL_PATTERN.matcher(url).matches();
    }

    /** Sends doses; an empty list only checks the connection. */
    static Result send(String url, String key, List<Dose> doses) {
        try {
            return post(url, body(key, doses));
        } catch (IOException e) {
            return Result.OFFLINE;
        }
    }

    private static String body(String key, List<Dose> doses) {
        try {
            JSONArray list = new JSONArray();
            for (Dose d : doses) {
                boolean taken = d.status.equals(Dose.TAKEN);
                list.put(new JSONObject()
                        .put("id", d.id)
                        .put("date", d.date())
                        .put("time", d.time())
                        .put("medicine", d.name)
                        .put("dosage", d.dosage)
                        .put("status", d.status)
                        .put("takenTime", d.takenTime())
                        .put("minutesLate", taken ? (Object) d.minutesLate() : "")
                        .put("snoozeCount", d.snoozes));
            }
            return new JSONObject().put("key", key).put("doses", list).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Result post(String url, String body) throws IOException {
        HttpURLConnection c = open(new URL(url));
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = body.getBytes("UTF-8");
            c.setFixedLengthStreamingMode(bytes.length);
            OutputStream out = c.getOutputStream();
            out.write(bytes);
            out.close();
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) return follow(new URL(c.getURL(), c.getHeaderField("Location")));
            return read(c, code);
        } finally {
            c.disconnect();
        }
    }

    /** Apps Script answers a POST with a redirect to a page holding the result, fetched with GET. */
    private static Result follow(URL target) throws IOException {
        // A sign-in page means the web app isn't open to "Anyone".
        if (target.getHost().equals("accounts.google.com")) return Result.NO_ACCESS;
        HttpURLConnection c = open(target);
        try {
            return read(c, c.getResponseCode());
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(URL url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setUseCaches(false);
        return c;
    }

    private static Result read(HttpURLConnection c, int code) throws IOException {
        if (code == 401 || code == 403) return Result.NO_ACCESS;
        if (code == 404 || code == 410) return Result.NOT_FOUND;
        if (code != 200) return Result.BUSY;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = c.getInputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0 && out.size() < MAX_RESPONSE; ) out.write(buffer, 0, n);
        try {
            JSONObject json = new JSONObject(out.toString("UTF-8"));
            if (json.optBoolean("ok")) return Result.OK;
            String error = json.optString("error");
            if (error.equals("bad_key")) return Result.BAD_KEY;
            if (error.equals("not_set_up")) return Result.NOT_SET_UP;
            if (error.equals("bad_headers")) return Result.BAD_HEADERS;
            if (error.equals("bad_request")) return Result.REJECTED;
            return Result.BUSY;
        } catch (JSONException e) {
            return Result.BUSY; // an HTML error page from Google
        }
    }
}
