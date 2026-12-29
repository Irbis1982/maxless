package ru.oneme.mirror;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 48);

        TextView title = new TextView(this);
        title.setText("Maxless");
        title.setTextSize(26);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("\nПриложение работает в двух режимах. На телефон с MAX установите режим "
                + "«Источник», на второй телефон — «Приёмник».\n");
        info.setTextSize(16);
        root.addView(info);

        Button sender = new Button(this);
        sender.setText("Источник (телефон с MAX)");
        sender.setOnClickListener(v -> startActivity(new Intent(this, SenderActivity.class)));
        root.addView(sender);

        Button receiver = new Button(this);
        receiver.setText("Приёмник (второй телефон)");
        receiver.setOnClickListener(v -> startActivity(new Intent(this, ReceiverActivity.class)));
        root.addView(receiver);

        Ui.styleTree(this, root);
        title.setTextSize(34);
        ScrollWrapper wrapper = new ScrollWrapper(this, root);
        wrapper.setBackground(Ui.gradient(this));
        setContentView(wrapper);
    }

    /** Wrap content in a scrollable column. */
    static final class ScrollWrapper extends android.widget.ScrollView {
        ScrollWrapper(Activity a, View content) {
            super(a);
            addView(content, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }
}
