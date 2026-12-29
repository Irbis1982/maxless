package ru.oneme.mirror;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

/** Source phone (with MAX): pair by QR or manually, grant notification access. */
public final class SenderActivity extends Activity {

    private static final int REQ_SCAN = 49374;

    private EditText serverEt, codeEt, secretEt;
    private TextView statusTv;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 48);

        TextView title = new TextView(this);
        title.setText("Источник — телефон с MAX");
        title.setTextSize(22);
        root.addView(title);

        statusTv = new TextView(this);
        statusTv.setTextSize(16);
        root.addView(statusTv);

        serverEt = field(root, "Адрес сервера (пусто = публичный ntfy.sh, или https://ваш.сервер)", Prefs.server(this));
        codeEt = field(root, "Код пары", Prefs.code(this));
        secretEt = field(root, "Секрет пары", Prefs.secret(this));

        Button scan = new Button(this);
        scan.setText("Сканировать QR с телефона-приёмника");
        scan.setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startActivityForResult(new Intent(this, ScanActivity.class), REQ_SCAN);
            } else {
                requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_SCAN);
            }
        });
        root.addView(scan);

        Button save = new Button(this);
        save.setText("Сохранить вручную");
        save.setOnClickListener(v -> {
            String code = codeEt.getText().toString().trim();
            String secret = secretEt.getText().toString().trim();
            if (code.isEmpty() || secret.isEmpty()) {
                Toast.makeText(this, "Нужны код пары и секрет пары — без них пара не создастся",
                        Toast.LENGTH_LONG).show();
                return;
            }
            // Blank server == public ntfy.sh (Prefs/Api normalize it), so the
            // common hand-entry case (code+secret only) pairs correctly.
            Prefs.savePair(this, serverEt.getText().toString(), code, secret);
            showSavedFields();
            refreshStatus();
            Toast.makeText(this, "Пара сохранена, проверяю сервер…", Toast.LENGTH_SHORT).show();
            checkServer(Prefs.server(this));
        });
        root.addView(save);

        Button test = new Button(this);
        test.setText("Проверить связь с сервером");
        test.setOnClickListener(v -> checkServer(serverEt.getText().toString()));
        root.addView(test);

        Button access = new Button(this);
        access.setText("Разрешить доступ к уведомлениям");
        access.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Откройте настройки уведомлений вручную", Toast.LENGTH_LONG).show();
            }
        });
        root.addView(access);

        TextView note = new TextView(this);
        note.setText("\nВ списке выберите «Maxless» и разрешите доступ — только так приложение "
                + "увидит входящие сообщения MAX.\nПосле этого оно само будет пересылать их на приёмник.");
        note.setTextSize(15);
        root.addView(note);

        Ui.styleTree(this, root);
        MainActivity.ScrollWrapper wrapper = new MainActivity.ScrollWrapper(this, root);
        wrapper.setBackground(Ui.gradient(this));
        setContentView(wrapper);
    }

    private EditText field(LinearLayout root, String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setSingleLine(value == null || !value.contains("\n"));
        if (value != null) et.setText(value);
        root.addView(et);
        return et;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_SCAN && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            startActivityForResult(new Intent(this, ScanActivity.class), REQ_SCAN);
        }
    }

    private void showSavedFields() {
        serverEt.setText(Prefs.server(this));
        codeEt.setText(Prefs.code(this));
        secretEt.setText(Prefs.secret(this));
    }

    private void checkServer(String rawServer) {
        String srv = Api.normalizeServer(rawServer);
        String label = Api.isNtfy(srv) ? "публичный ntfy.sh" : srv;
        new Thread(() -> {
            boolean ok = Api.health(srv);
            runOnUiThread(() -> Toast.makeText(this,
                    ok ? "Сервер отвечает: " + label
                       : "Сервер НЕ отвечает: " + label
                            + " (проверьте адрес и интернет на обоих телефонах)",
                    Toast.LENGTH_LONG).show());
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SCAN || resultCode != RESULT_OK || data == null) return;
        String scanned = data.getStringExtra("SCAN_RESULT");
        if (scanned == null) return;
        try {
            JSONObject o = new JSONObject(scanned);
            Prefs.savePair(this, o.optString("server", ""),
                    o.optString("code", ""), o.optString("secret", ""));
            if (!Prefs.isPaired(this)) {
                Toast.makeText(this, "В QR нет кода или секрета пары", Toast.LENGTH_LONG).show();
            } else {
                showSavedFields();
                Toast.makeText(this, "Телефоны спарены, проверяю сервер…", Toast.LENGTH_SHORT).show();
                checkServer(Prefs.server(this));
            }
        } catch (Exception e) {
            Toast.makeText(this, "Это не QR-код Maxless", Toast.LENGTH_LONG).show();
        }
        refreshStatus();
    }

    private void refreshStatus() {
        boolean paired = Prefs.isPaired(this);
        boolean access = isNotificationAccessGranted();
        boolean maxInstalled = isMaxInstalled();
        statusTv.setText("\nПара: " + (paired ? "создана (" + Prefs.code(this) + ")" : "нет")
                + "\nДоступ к уведомлениям: " + (access ? "есть" : "НЕТ — нажмите кнопку ниже")
                + "\nMAX установлен: " + (maxInstalled ? "да" : "нет")
                + "\n");
    }

    private boolean isNotificationAccessGranted() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private boolean isMaxInstalled() {
        try {
            getPackageManager().getPackageInfo(Prefs.MAX_PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }
}
