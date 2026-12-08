package com.pyztech.autosend;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_FILE = 11;

    private SharedPreferences sp;
    private TextView tvFile;
    private TextView tvStatus;
    private EditText etChar, etWait, etInterval, etJitter, etFrom, etTo;
    private CheckBox cbSend, cbLoop, cbScreen;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences("cfg", 0);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0A0F1A);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, dp(36), pad, dp(32));
        sv.addView(root);

        root.addView(label("PYZ AUTOSEND", 24, 0xFF22D3EE));
        root.addView(label("Gõ từng dòng TXT, tự bấm gửi, chạy treo theo khoảng thời gian.", 13, 0xFF94A3B8));

        tvStatus = label("", 14, 0xFFE2E8F0);
        tvStatus.setPadding(0, dp(14), 0, 0);
        root.addView(tvStatus);

        Button bAcc = button("1. BẬT TRỢ NĂNG (ACCESSIBILITY)", 0xFF334155);
        bAcc.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(bAcc);

        Button bFile = button("2. CHỌN FILE TXT", 0xFF7C3AED);
        bFile.setOnClickListener(v -> pickFile());
        root.addView(bFile);
        tvFile = label("", 14, 0xFFE2E8F0);
        root.addView(tvFile);

        Button bReset = button("Về dòng 1", 0xFF334155);
        bReset.setOnClickListener(v -> {
            sp.edit().putInt("nextLine", 1).apply();
            refresh();
        });
        root.addView(bReset);

        root.addView(label("CÀI ĐẶT", 16, 0xFF22D3EE));
        etChar = field(root, "Tốc độ gõ (ms mỗi ký tự, 10-300)", "charMs", 30);
        etWait = field(root, "Chờ sau khi gửi (ms, 200-10000)", "waitMs", 1500);
        etInterval = field(root, "Khoảng cách giữa 2 tin (giây, 0-86400). Treo: 600 = 10 phút", "intervalSec", 5);
        etJitter = field(root, "Lệch ngẫu nhiên khoảng cách (%, 0-50)", "jitter", 0);
        etFrom = field(root, "Chỉ gửi từ giờ (0-23)", "fromH", 0);
        etTo = field(root, "...đến giờ (1-24). 0 và 24 = cả ngày", "toH", 24);
        cbSend = check(root, "Tự bấm gửi sau mỗi dòng", "autoSend", true);
        cbLoop = check(root, "Hết file thì quay lại dòng 1 (lặp)", "loop", false);
        cbScreen = check(root, "Giữ màn hình sáng khi chạy", "screenOn", true);

        Button bStart = button("3. BẮT ĐẦU", 0xFF059669);
        bStart.setOnClickListener(v -> start());
        root.addView(bStart);

        Button bStop = button("DỪNG", 0xFFDC2626);
        bStop.setOnClickListener(v -> stopNow());
        root.addView(bStop);

        root.addView(label("Cách dùng: bấm BẮT ĐẦU, mở app chat, chạm vào ô nhập tin nhắn là nó tự chạy. "
                + "Dừng bằng nút DỪNG hoặc nút DỪNG trong thanh thông báo.", 12, 0xFF94A3B8));

        setContentView(sv);
        sv.setAlpha(0f);
        sv.animate().alpha(1f).setDuration(400).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void start() {
        if (sp.getString("uri", "").isEmpty()) {
            toast("Chọn file TXT trước");
            return;
        }
        AutoService s = AutoService.instance;
        if (s == null) {
            toast("Bật Pyz AutoSend trong Trợ năng trước");
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        saveCfg();
        s.begin();
        toast("Mở app chat rồi chạm vào ô nhập tin nhắn");
        moveTaskToBack(true);
    }

    private void stopNow() {
        AutoService s = AutoService.instance;
        if (s != null) s.requestStop("Đã dừng (nút DỪNG)");
        refresh();
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignore) { }
            sp.edit().putString("uri", u.toString()).putString("name", displayName(u)).putInt("nextLine", 1).apply();
            refresh();
        }
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignore) { }
        return "file.txt";
    }

    private void saveCfg() {
        sp.edit()
                .putInt("charMs", num(etChar, 30, 10, 300))
                .putInt("waitMs", num(etWait, 1500, 200, 10000))
                .putInt("intervalSec", num(etInterval, 5, 0, 86400))
                .putInt("jitter", num(etJitter, 0, 0, 50))
                .putInt("fromH", num(etFrom, 0, 0, 23))
                .putInt("toH", num(etTo, 24, 1, 24))
                .putBoolean("autoSend", cbSend.isChecked())
                .putBoolean("loop", cbLoop.isChecked())
                .putBoolean("screenOn", cbScreen.isChecked())
                .apply();
    }

    private int num(EditText e, int def, int min, int max) {
        try {
            int v = Integer.parseInt(e.getText().toString().trim());
            return Math.max(min, Math.min(max, v));
        } catch (Exception ex) {
            return def;
        }
    }

    private void refresh() {
        String name = sp.getString("name", "");
        tvFile.setText((name.isEmpty() ? "Chưa chọn file" : "File: " + name)
                + "\nDòng kế tiếp: " + sp.getInt("nextLine", 1));
        boolean on = AutoService.instance != null;
        tvStatus.setText("Trợ năng: " + (on ? "ĐÃ BẬT" : "CHƯA BẬT") + "\nTrạng thái: " + AutoService.status);
        tvStatus.animate().alpha(0.5f).setDuration(60).withEndAction(() -> tvStatus.animate().alpha(1f).setDuration(100).start()).start();
    }

    // ---------- UI helpers ----------

    private TextView label(String text, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(8), 0, dp(2));
        return t;
    }

    private Button button(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        b.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    break;
            }
            return false;
        });
        return b;
    }

    private EditText field(LinearLayout root, String text, String key, int def) {
        root.addView(label(text, 13, 0xFFCBD5E1));
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSingleLine(true);
        e.setTextColor(0xFFFFFFFF);
        e.setText(String.valueOf(sp.getInt(key, def)));
        root.addView(e);
        return e;
    }

    private CheckBox check(LinearLayout root, String text, String key, boolean def) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setTextColor(0xFFE2E8F0);
        c.setChecked(sp.getBoolean(key, def));
        root.addView(c);
        return c;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }
}
