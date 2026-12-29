package ru.oneme.mirror;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** One MAX chat (private person, group or channel) with its forwarded messages. */
public final class ChatActivity extends Activity {

    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String chatExtra = getIntent().getStringExtra("chat");
        final String chat = chatExtra == null ? "MAX" : chatExtra;
        setTitle(chat);

        ListView list = new ListView(this);
        list.setBackgroundColor(Color.TRANSPARENT);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(0);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, 0);
        list.setClipToPadding(false);

        Store store = new Store(this);
        final List<Store.Msg> msgs = new ArrayList<>(store.messagesFor(chat));
        store.close();

        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return msgs.isEmpty() ? 1 : msgs.size(); }
            @Override public Object getItem(int pos) { return msgs.isEmpty() ? null : msgs.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View convertView, ViewGroup parent) {
                if (msgs.isEmpty()) {
                    TextView t = new TextView(ChatActivity.this);
                    t.setText("Сообщений пока нет");
                    t.setTextColor(Ui.TX_SUB);
                    t.setPadding(pad, pad, pad, pad);
                    return t;
                }
                Store.Msg m = msgs.get(pos);
                return Ui.messageRow(ChatActivity.this, m.author, chat, m.text,
                        TIME.format(new Date(m.ts)));
            }
        });

        TextView footer = new TextView(this);
        footer.setText("Только входящие сообщения из уведомлений MAX. Ответы отсюда не отправляются.");
        footer.setTextColor(Ui.TX_SUB);
        footer.setPadding(24, 24, 24, 24);

        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setBackground(Ui.gradient(this));
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.addView(list, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(footer);
        setContentView(root);
    }
}
