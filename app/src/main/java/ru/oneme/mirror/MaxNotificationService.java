package ru.oneme.mirror;

import android.app.Notification;
import android.app.Person;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs on the phone with MAX installed. For every new MAX notification it
 * extracts chat / author / text and queues it for the relay server.
 * Works as-is: whatever MAX puts into the notification is what gets forwarded.
 */
public final class MaxNotificationService extends NotificationListenerService {

    private static final Object LOCK = new Object();

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        // Flush anything queued while the server/receiver was unreachable,
        // instead of waiting for the next MAX notification to arrive.
        new Thread(this::flushPending).start();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || !Prefs.MAX_PACKAGE.equals(sbn.getPackageName())) return;
        if (!Prefs.isPaired(this)) return;

        Parsed p = parse(sbn);
        if (p == null || p.text.isEmpty()) return;

        // The same notification is re-posted as the conversation grows; forward each text once.
        String hash = Integer.toHexString((p.chat + "\n" + p.author + "\n" + p.text).hashCode());
        SharedPreferences prefs = Prefs.get(this);
        String dedupeKey = "sent_" + sbn.getKey();
        if (hash.equals(prefs.getString(dedupeKey, ""))) return;
        prefs.edit().putString(dedupeKey, hash).apply();

        enqueue(p);
        new Thread(this::flushPending).start();
    }

    private static final class Parsed {
        String chat = "MAX", author = "", text = "";
    }

    private Parsed parse(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return null;
        Bundle extras = n.extras;

        String title = str(extras.getCharSequence(Notification.EXTRA_TITLE));
        String convTitle = str(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));

        // MessagingStyle notifications carry per-message author + text.
        String author = "";
        String text = "";
        Parcelable[] msgs = null;
        try {
            msgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        } catch (Exception ignored) {
        }
        if (msgs != null && msgs.length > 0) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            text = str(last.getCharSequence(Notification.EXTRA_TEXT));
            Object sender = last.get("android.sender"); // Notification.EXTRA_SENDER is not public API
            if (sender instanceof Person) {
                CharSequence name = ((Person) sender).getName();
                if (name != null) author = name.toString();
            }
        }
        if (text.isEmpty()) {
            text = str(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        }
        if (text.isEmpty()) {
            text = str(extras.getCharSequence(Notification.EXTRA_TEXT));
        }
        if (text.isEmpty()) return null;

        Parsed p = new Parsed();
        p.text = text;
        if (!convTitle.isEmpty()) {
            p.chat = convTitle;                 // group / channel name
            p.author = author;                  // may be "" — shown as-is
        } else if (!title.isEmpty()) {
            p.chat = title;                     // private chat: title is the person
            p.author = author.isEmpty() ? title : author;
        } else {
            p.chat = "MAX";
        }
        return p;
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    // ---- pending queue (survives offline periods, flushed on next MAX notification) ----

    private void enqueue(Parsed p) {
        synchronized (LOCK) {
            SharedPreferences prefs = Prefs.get(this);
            JSONArray q = readPending(prefs);
            try {
                JSONObject m = new JSONObject();
                m.put("chat", p.chat);
                m.put("author", p.author);
                m.put("text", p.text);
                m.put("ts", System.currentTimeMillis());
                q.put(m);
                while (q.length() > 200) q.remove(0);
            } catch (Exception ignored) {
            }
            prefs.edit().putString("pending", q.toString()).apply();
        }
    }

    private JSONArray readPending(SharedPreferences prefs) {
        try {
            return new JSONArray(prefs.getString("pending", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void flushPending() {
        synchronized (LOCK) {
            if (!Prefs.isPaired(this)) return;
            SharedPreferences prefs = Prefs.get(this);
            JSONArray q = readPending(prefs);
            List<JSONObject> remaining = new ArrayList<>();
            for (int i = 0; i < q.length(); i++) {
                JSONObject m = q.optJSONObject(i);
                if (m == null) continue;
                boolean ok = Api.push(Prefs.server(this), Prefs.code(this), Prefs.secret(this),
                        m.optString("chat", "MAX"), m.optString("author", ""),
                        m.optString("text", ""), m.optLong("ts", System.currentTimeMillis()));
                if (!ok) remaining.add(m);
            }
            JSONArray left = new JSONArray();
            for (JSONObject m : remaining) left.put(m);
            prefs.edit().putString("pending", left.toString()).apply();
        }
    }
}
