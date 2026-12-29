package ru.oneme.mirror;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONArray;
import org.json.JSONObject;

/** Foreground service on the receiver phone: polls the relay every few seconds. */
public final class PollService extends Service {

    private static final String CHANNEL_STATUS = "mirror_status";
    private static final String CHANNEL_MSGS = "mirror_messages";
    private static final int NOTIF_ID = 1001;

    private volatile boolean running;
    private Thread thread;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels();
        Notification fg = new Notification.Builder(this, CHANNEL_STATUS)
                .setContentTitle("Maxless")
                .setContentText("Приём сообщений MAX включён")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, fg, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, fg);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (thread == null) {
            running = true;
            thread = new Thread(this::loop);
            thread.start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (thread != null) thread.interrupt();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void loop() {
        Store store = new Store(this);
        while (running) {
            try {
                if (Prefs.isPaired(this)) {
                    JSONArray msgs = Api.poll(Prefs.server(this), Prefs.code(this),
                            Prefs.secret(this), Prefs.cursor(this));
                    if (msgs != null) {
                        String cursor = Prefs.cursor(this);
                        String initialCursor = cursor;
                        for (int i = 0; i < msgs.length(); i++) {
                            JSONObject m = msgs.optJSONObject(i);
                            if (m == null) continue;
                            String uid = m.optString("uid", "");
                            if (!uid.isEmpty() && uid.equals(initialCursor)) continue; // boundary redelivery
                            store.insert(Prefs.nextLocalSeq(this), uid, m.optString("chat", "MAX"),
                                    m.optString("author", ""), m.optString("text", ""),
                                    m.optLong("ts", System.currentTimeMillis()));
                            if (!uid.isEmpty()) cursor = uid;
                            notifyNew(m.optString("chat", "MAX"), m.optString("author", ""),
                                    m.optString("text", ""));
                        }
                        if (!cursor.equals(Prefs.cursor(this))) Prefs.setCursor(this, cursor);
                    }
                }
            } catch (Exception ignored) {
            }
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                break;
            }
        }
        store.close();
    }

    private void notifyNew(String chat, String author, String text) {
        String body = author.isEmpty() || author.equals(chat) ? text : author + ": " + text;
        Notification n = new Notification.Builder(this, CHANNEL_MSGS)
                .setContentTitle(chat)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setAutoCancel(true)
                .build();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify((int) (System.currentTimeMillis() % 100000), n);
    }

    private void createChannels() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL_STATUS, "Статус приёма", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL_MSGS, "Сообщения MAX", NotificationManager.IMPORTANCE_DEFAULT));
    }
}
