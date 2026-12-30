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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Receiver phone: tabs Чаты / История / Пара (QR + polling controls). */
public final class ReceiverActivity extends Activity {

    private static final int TAB_CHATS = 0, TAB_HISTORY = 1, TAB_PAIR = 2;

    private EditText serverEt;
    private ImageView qrIv;
    private TextView pairTv;
    private TextView historyTv;
    private ListView chatList;
    private ListView allList;
    private final Button[] tabButtons = new Button[3];
    private final View[] panels = new View[3];
    private int currentTab;
    private Store store;
    private final List<Store.ChatSummary> summaries = new ArrayList<>();
    private final List<Store.Msg> allMsgs = new ArrayList<>();
    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (36 * d), (int) (44 * d), (int) (36 * d), (int) (36 * d));

        TextView title = new TextView(this);
        title.setText("Приёмник — второй телефон");
        title.setTextSize(22);
        root.addView(title);

        // --- tab bar ---
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"Чаты", "История", "Пара"};
        for (int i = 0; i < 3; i++) {
            Button b = new Button(this);
            b.setText(labels[i]);
            final int idx = i;
            b.setOnClickListener(v -> showTab(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (48 * d), 1f);
            lp.leftMargin = i == 0 ? 0 : (int) (8 * d);
            b.setLayoutParams(lp);
            tabs.addView(b);
            tabButtons[i] = b;
        }
        root.addView(tabs);

        // --- panel: chats ---
        LinearLayout chatsPanel = new LinearLayout(this);
        chatsPanel.setOrientation(LinearLayout.VERTICAL);
        historyTv = new TextView(this);
        historyTv.setTextSize(14);
        chatsPanel.addView(historyTv);
        Button refresh = new Button(this);
        refresh.setText("Обновить список чатов");
        refresh.setOnClickListener(v -> refreshChats());
        chatsPanel.addView(refresh);
        chatList = new ListView(this);
        chatList.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos < 0 || pos >= summaries.size()) return;
            Intent i = new Intent(this, ChatActivity.class);
            i.putExtra("chat", summaries.get(pos).chat);
            startActivity(i);
        });
        chatsPanel.addView(chatList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- panel: history (all messages, newest first) ---
        LinearLayout historyPanel = new LinearLayout(this);
        historyPanel.setOrientation(LinearLayout.VERTICAL);
        TextView histHint = new TextView(this);
        histHint.setText("Все сообщения подряд, новые сверху. Полный архив хранится в приложении.\n");
        histHint.setTextSize(14);
        historyPanel.addView(histHint);
        allList = new ListView(this);
        historyPanel.addView(allList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        Button refreshHist = new Button(this);
        refreshHist.setText("Обновить историю");
        refreshHist.setOnClickListener(v -> refreshChats());
        historyPanel.addView(refreshHist);

        // --- panel: pair / QR / polling (scrollable, so nothing runs off-screen) ---
        LinearLayout pairPanel = new LinearLayout(this);
        pairPanel.setOrientation(LinearLayout.VERTICAL);
        ScrollView pairScroll = new ScrollView(this);
        LinearLayout pairInner = new LinearLayout(this);
        pairInner.setOrientation(LinearLayout.VERTICAL);
        pairScroll.addView(pairInner);
        pairPanel.addView(pairScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        serverEt = new EditText(this);
        serverEt.setHint("Пусто = публичный ntfy.sh, или https://ваш.сервер");
        serverEt.setText(Prefs.server(this));
        pairInner.addView(serverEt);

        Button gen = new Button(this);
        gen.setText("Создать пару и показать QR");
        gen.setOnClickListener(v -> generatePair());
        pairInner.addView(gen);

        qrIv = new ImageView(this);
        qrIv.setAdjustViewBounds(true);
        qrIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int qrPx = (int) (320 * d);
        pairInner.addView(qrIv, new LinearLayout.LayoutParams(qrPx, qrPx));

        pairTv = new TextView(this);
        pairTv.setTextSize(15);
        pairTv.setPadding(0, (int) (8 * d), 0, (int) (8 * d));
        pairInner.addView(pairTv);

        Button start = new Button(this);
        start.setText("Запустить приём сообщений");
        start.setOnClickListener(v -> startPolling());
        pairInner.addView(start);

        Button stop = new Button(this);
        stop.setText("Остановить приём");
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, PollService.class));
            Toast.makeText(this, "Приём остановлен", Toast.LENGTH_SHORT).show();
        });
        pairInner.addView(stop);

        panels[TAB_CHATS] = chatsPanel;
        panels[TAB_HISTORY] = historyPanel;
        panels[TAB_PAIR] = pairPanel;
        for (View p : panels) {
            root.addView(p, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }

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
        currentTab = Prefs.isPaired(this) ? TAB_CHATS : TAB_PAIR;
        refreshChats();
        applyTabs();
    }

    private void showTab(int idx) {
        currentTab = idx;
        applyTabs();
        if (idx == TAB_CHATS || idx == TAB_HISTORY) refreshChats();
    }

    private void applyTabs() {
        for (int i = 0; i < 3; i++) {
            panels[i].setVisibility(i == currentTab ? View.VISIBLE : View.GONE);
            Button b = tabButtons[i];
            if (i == currentTab) {
                b.setBackground(Ui.tabSelected(this));
                b.setTextColor(Ui.TX_ACCENT_BTN);
            } else {
                b.setBackground(Ui.tabUnselected(this));
                b.setTextColor(Ui.TX);
            }
        }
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
        showTab(TAB_PAIR);
        refreshChats();
    }

    private void startPolling() {
        if (!Prefs.isPaired(this)) {
            Toast.makeText(this, "Сначала создайте пару", Toast.LENGTH_LONG).show();
            showTab(TAB_PAIR);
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
        allMsgs.clear();
        allMsgs.addAll(store.allMessages(500));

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

        allList.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return allMsgs.isEmpty() ? 1 : allMsgs.size(); }
            @Override public Object getItem(int pos) { return allMsgs.isEmpty() ? null : allMsgs.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View convertView, ViewGroup parent) {
                if (allMsgs.isEmpty()) {
                    TextView t = new TextView(ReceiverActivity.this);
                    t.setText("Сообщений пока нет. Запустите приём во вкладке «Пара».");
                    t.setTextColor(Ui.TX_SUB);
                    int p = (int) (16 * getResources().getDisplayMetrics().density);
                    t.setPadding(p, p, p, p);
                    return t;
                }
                Store.Msg m = allMsgs.get(pos);
                String who = (m.author == null || m.author.isEmpty() || m.author.equals(m.chat))
                        ? m.chat : m.chat + " · " + m.author;
                return Ui.messageRow(ReceiverActivity.this, who, m.chat, m.text,
                        TIME.format(new Date(m.ts)));
            }
        });

        int total = store.count();
        if (historyTv != null) {
            historyTv.setText("Сохранено сообщений: " + total
                    + "\nИстория хранится в приложении бессрочно и не очищается сама — "
                    + "сотрётся только при создании новой пары.\n");
        }
        if (tabButtons[TAB_HISTORY] != null) {
            tabButtons[TAB_HISTORY].setText(total > 0 ? "История (" + total + ")" : "История");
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
