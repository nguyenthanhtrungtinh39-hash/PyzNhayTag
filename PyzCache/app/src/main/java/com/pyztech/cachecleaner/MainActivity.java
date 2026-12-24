package com.pyztech.cachecleaner;

import android.app.Activity;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import rikka.shizuku.Shizuku;
import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final int REQUEST_CODE = 701;
    private TextView status;
    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        if (requestCode == REQUEST_CODE && grantResult == PackageManager.PERMISSION_GRANTED) {
            schedule();
            runNow();
        } else if (requestCode == REQUEST_CODE) {
            showStatus("Bạn chưa cấp quyền Shizuku.");
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Shizuku.addRequestPermissionResultListener(permissionListener);
        getWindow().getDecorView().setBackgroundColor(Color.rgb(8, 9, 14));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(30, 48, 30, 30);
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = new TextView(this);
        title.setText("PYZ CACHE");
        title.setTextColor(0xFFFF304B);
        title.setTextSize(30);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("PYZTECH  •  SHIZUKU EDITION\nTự động yêu cầu Android dọn cache mỗi 15 phút.\nKhông xóa dữ liệu ứng dụng, tài khoản hay ảnh/tệp cá nhân.");
        sub.setTextColor(0xFFD1D5DB);
        sub.setTextSize(14);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 16, 0, 24);
        root.addView(sub);

        status = new TextView(this);
        status.setTextColor(0xFF7DE6AC);
        status.setTextSize(14);
        status.setPadding(0, 12, 0, 22);
        root.addView(status);

        addButton(root, "KẾT NỐI / CẤP QUYỀN SHIZUKU", v -> connect());
        addButton(root, "BẬT TỰ ĐỘNG 15 PHÚT", v -> {
            if (!hasPermission()) { connect(); return; }
            schedule();
            showStatus("Đã bật lịch 15 phút. Android có thể trì hoãn khi ngủ sâu/tiết kiệm pin.");
        });
        addButton(root, "DỌN CACHE NGAY", v -> {
            if (!hasPermission()) { connect(); return; }
            runNow();
        });
        addButton(root, "TẮT LỊCH TỰ ĐỘNG", v -> {
            WorkManager.getInstance(this).cancelUniqueWork("pyz-cache-15m");
            showStatus("Đã tắt lịch tự động.");
        });
        setContentView(root);
        refreshStatus();
    }

    private void addButton(LinearLayout root, String text, android.view.View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFB3263E));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 12;
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        root.addView(b);
    }

    private boolean hasPermission() {
        return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
    }

    private void connect() {
        if (!Shizuku.pingBinder()) {
            showStatus("Mở Shizuku và khởi động dịch vụ trước, sau đó quay lại đây.");
            return;
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            schedule();
            runNow();
        } else {
            Shizuku.requestPermission(REQUEST_CODE);
        }
    }

    private void schedule() {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(CleanWorker.class, 15, TimeUnit.MINUTES)
                .addTag("pyz-cache").build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "pyz-cache-15m", ExistingPeriodicWorkPolicy.UPDATE, request);
        getSharedPreferences("pyz_cache", 0).edit().putBoolean("enabled", true).apply();
    }

    private void runNow() {
        WorkManager.getInstance(this).enqueue(
                new androidx.work.OneTimeWorkRequest.Builder(CleanWorker.class).build());
        showStatus("Đã xếp hàng dọn cache. Chờ tác vụ chạy để xem kết quả.");
    }

    private void refreshStatus() {
        long last = getSharedPreferences("pyz_cache", 0).getLong("last_run", 0);
        String result = getSharedPreferences("pyz_cache", 0).getString("last_result", "Chưa có lần dọn nào.");
        String when = last == 0 ? "Chưa chạy" : DateFormat.getDateTimeInstance().format(new Date(last));
        showStatus("Shizuku: " + (hasPermission() ? "ĐÃ KẾT NỐI" : "CHƯA CẤP QUYỀN")
                + "\nLần chạy gần nhất: " + when + "\n" + result);
    }

    private void showStatus(String message) {
        if (status != null) status.setText(message);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener);
        super.onDestroy();
    }
}
