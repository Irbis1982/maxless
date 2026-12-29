package ru.oneme.mirror;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Talks to the relay. Two transports:
 *  - server URL (self-hosted, server/server.py): POST /push, GET /poll
 *  - server == "ntfy": public ntfy.sh instance, no own server needed.
 *    The pair secret doubles as a random 128-bit ntfy topic name — whoever
 *    knows the topic can read/write it, so treat the QR like a password.
 * poll() always returns normalized messages: {chat, author, text, ts, uid}.
 */
public final class Api {
    public static final String NTFY = "ntfy";
    private static final String NTFY_BASE = "https://ntfy.sh";

    private Api() {}

    /**
     * Canonical server value stored in prefs / QR codes.
     * Empty or any spelling of the public relay means "ntfy" — this is what
     * a user typing the pair by hand will (not) enter for the server field,
     * so an empty manual server must still produce a working pair.
     */
    public static String normalizeServer(String server) {
        if (server == null) return NTFY;
        String s = server.trim().replaceAll("/+$", "");
        String lower = s.toLowerCase(java.util.Locale.US);
        if (s.isEmpty() || lower.equals("ntfy") || lower.equals("ntfy.sh")
                || lower.equals("https://ntfy.sh") || lower.equals("http://ntfy.sh")) {
            return NTFY;
        }
        return s;
    }

    public static boolean isNtfy(String server) { return NTFY.equals(normalizeServer(server)); }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while (in != null && (n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/json");
        return c;
    }

    public static boolean health(String server) {
        server = normalizeServer(server);
        try {
            String url = isNtfy(server) ? NTFY_BASE + "/" : server + "/health";
            HttpURLConnection c = open(url);
            return c.getResponseCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean push(String server, String code, String secret,
                               String chat, String author, String text, long ts) {
        server = normalizeServer(server);
        try {
            JSONObject inner = new JSONObject();
            inner.put("chat", chat);
            inner.put("author", author);
            inner.put("text", text);
            inner.put("ts", ts);

            HttpURLConnection c;
            byte[] payload;
            if (isNtfy(server)) {
                JSONObject body = new JSONObject();
                body.put("topic", secret);
                body.put("title", chat);
                body.put("message", inner.toString());
                payload = body.toString().getBytes(StandardCharsets.UTF_8);
                c = open(NTFY_BASE + "/");
            } else {
                inner.put("code", code);
                inner.put("secret", secret);
                payload = inner.toString().getBytes(StandardCharsets.UTF_8);
                c = open(server + "/push");
            }
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setFixedLengthStreamingMode(payload.length);
            try (OutputStream os = c.getOutputStream()) { os.write(payload); }
            int status = c.getResponseCode();
            if (status >= 200 && status < 300) return true;
            try (InputStream err = c.getErrorStream()) { readAll(err); }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * @param cursor custom server: numeric id as string ("0" initially);
     *               ntfy: last ntfy message id ("" initially)
     * @return normalized messages array, or null on error
     */
    public static JSONArray poll(String server, String code, String secret, String cursor) {
        server = normalizeServer(server);
        try {
            if (isNtfy(server)) return pollNtfy(secret, cursor == null ? "" : cursor);
            long after = 0;
            try { after = Long.parseLong(cursor); } catch (Exception ignored) { }
            String url = server + "/poll?code=" + code + "&secret=" + secret + "&after=" + after;
            HttpURLConnection c = open(url);
            if (c.getResponseCode() != 200) return null;
            String resp;
            try (InputStream in = c.getInputStream()) { resp = readAll(in); }
            JSONArray raw = new JSONObject(resp).optJSONArray("messages");
            JSONArray out = new JSONArray();
            if (raw != null) {
                for (int i = 0; i < raw.length(); i++) {
                    JSONObject m = raw.optJSONObject(i);
                    if (m == null) continue;
                    JSONObject n = new JSONObject();
                    n.put("chat", m.optString("chat", "MAX"));
                    n.put("author", m.optString("author", ""));
                    n.put("text", m.optString("text", ""));
                    n.put("ts", m.optLong("ts", System.currentTimeMillis()));
                    n.put("uid", m.optString("id", ""));
                    out.put(n);
                }
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONArray pollNtfy(String topic, String sinceId) throws Exception {
        String url = NTFY_BASE + "/" + topic + "/json?poll=1"
                + (sinceId.isEmpty() ? "" : "&since=" + sinceId);
        HttpURLConnection c = open(url);
        if (c.getResponseCode() != 200) return null;
        JSONArray out = new JSONArray();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                JSONObject ev = new JSONObject(line);
                if (!"message".equals(ev.optString("event"))) continue;
                JSONObject inner;
                try {
                    inner = new JSONObject(ev.optString("message", "{}"));
                } catch (Exception e) {
                    continue;
                }
                JSONObject n = new JSONObject();
                n.put("chat", inner.optString("chat", ev.optString("title", "MAX")));
                n.put("author", inner.optString("author", ""));
                n.put("text", inner.optString("text", ""));
                n.put("ts", inner.optLong("ts", ev.optLong("time", 0) * 1000L));
                n.put("uid", ev.optString("id", ""));
                if (!n.optString("text").isEmpty()) out.put(n);
            }
        }
        return out;
    }
}
