package ru.oneme.mirror;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Receiver phone: creates a pair, shows QR, lists chats grouped by MAX chat. */
public final class ReceiverActivity extends Activity {

    private EditText serverEt;
    private ImageView qrIv;
    private TextView pairTv;
    private TextView historyTv;
    private ListView chatList;
    private Store store;
    private final List<Store.ChatSummary> summaries = new ArrayList<>();
    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 48);

        TextView title = new TextView(this);
        title.setText("Приёмник — второй телефон");
        title.setTextSize(22);
        root.addView(title);

        serverEt = new EditText(this);
        serverEt.setHint("Пусто = публичный ntfy.sh, или https://ваш.сервер");
        serverEt.setText(Prefs.server(this));
        root.addView(serverEt);

        Button gen = new Button(this);
        gen.setText("Создать пару и показать QR");
        gen.setOnClickListener(v -> generatePair());
        root.addView(gen);

        qrIv = new ImageView(this);
        qrIv.setAdjustViewBounds(true);
        qrIv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int qrPx = (int) (320 * getResources().getDisplayMetrics().density);
        root.addView(qrIv, new LinearLayout.LayoutParams(qrPx, qrPx));

        pairTv = new TextView(this);
        pairTv.setTextSize(15);
        root.addView(pairTv);

        Button start = new Button(this);
        start.setText("Запустить приём сообщений");
        start.setOnClickListener(v -> startPolling());
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("Остановить приём");
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, PollService.class));
            Toast.makeText(this, "Приём остановлен", Toast.LENGTH_SHORT).show();
        });
        root.addView(stop);

        Button refresh = new Button(this);
        refresh.setText("Обновить список чатов");
        refresh.setOnClickListener(v -> refreshChats());
        root.addView(refresh);

        historyTv = new TextView(this);
        historyTv.setTextSize(14);
        root.addView(historyTv);

        chatList = new ListView(this);
        chatList.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos < 0 || pos >= summaries.size()) return;
            Intent i = new Intent(this, ChatActivity.class);
            i.putExtra("chat", summaries.get(pos).chat);
            startActivity(i);
        });
        root.addView(chatList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Ui.styleTree(this, root);
        root.setBackground(Ui.gradient(this));
        setContentView(root);

        if (Prefs.isPaired(this)) {
            pairTv.setText("Ваша пара: код " + Prefs.code(this)
                    + "\nСервер: " + Prefs.server(this)
                    + "\n(чтобы показать QR заново, нажмите «Создать пару» — сообщения очистятся)");
            try {
                qrIv.setImageBitmap(QrUtil.encode(pairJson(
                        Prefs.server(this), Prefs.code(this), Prefs.secret(this)), 1024));
            } catch (Exception ignored) {
            }
        }
        refreshChats();
    }

    private String pairJson(String server, String code, String secret) throws Exception {
        JSONObject o = new JSONObject();
        o.put("server", server);
        o.put("code", code);
        o.put("secret", secret);
        return o.toString();
    }

    private void generatePair() {
        String server = serverEt.getText().toString().trim().replaceAll("/+$", "");
        if (server.isEmpty()) server = Api.NTFY; // public relay, no own server needed
        SecureRandom rnd = new SecureRandom();
        String code = String.format(Locale.US, "%06d", rnd.nextInt(1_000_000));
        StringBuilder secret = new StringBuilder();
        for (int i = 0; i < 32; i++) secret.append("0123456789abcdef".charAt(rnd.nextInt(16)));

        Prefs.savePair(this, server, code, secret.toString());
        Prefs.resetPairCursor(this);
        store.clear();
        stopService(new Intent(this, PollService.class));

        try {
            qrIv.setImageBitmap(QrUtil.encode(pairJson(server, code, secret.toString()), 1024));
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось построить QR: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        pairTv.setText("Код пары: " + code
                + "\nРелей: " + (Api.isNtfy(server) ? "публичный ntfy.sh (без своего сервера)" : server)
                + "\nОтсканируйте этот QR на телефоне с MAX (режим «Источник»)."
                + "\nВручную на источнике: сервер — оставьте пустым, "
                + "код " + code + ", секрет " + secret);
        refreshChats();
    }

    private void startPolling() {
        if (!Prefs.isPaired(this)) {
            Toast.makeText(this, "Сначала создайте пару", Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
        Intent i = new Intent(this, PollService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        Toast.makeText(this, "Приём запущен — сворачивайте приложение, сообщения придут уведомлениями",
                Toast.LENGTH_LONG).show();
    }

    private void refreshChats() {
        summaries.clear();
        summaries.addAll(store.chats());
        chatList.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return summaries.size(); }
            @Override public Object getItem(int pos) { return summaries.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View convertView, ViewGroup parent) {
                Store.ChatSummary s = summaries.get(pos);
                String who = (s.lastAuthor == null || s.lastAuthor.isEmpty() || s.lastAuthor.equals(s.chat))
                        ? "" : s.lastAuthor + ": ";
                String sub = who + s.lastText + "  •  " + s.count + " сообщ.";
                return Ui.chatRow(ReceiverActivity.this, s.chat, sub, TIME.format(new Date(s.lastTs)));
            }
        });
        if (historyTv != null) {
            historyTv.setText("Сохранено сообщений: " + store.count()
                    + "\nИстория хранится на этом телефоне бессрочно и не очищается сама — "
                    + "сотрётся только при создании новой пары.\n");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshChats();
    }

    @Override
    protected void onDestroy() {
        if (store != null) store.close();
        super.onDestroy();
    }
}
