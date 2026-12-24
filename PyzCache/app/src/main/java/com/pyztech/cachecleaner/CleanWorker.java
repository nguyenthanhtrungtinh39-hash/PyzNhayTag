package com.pyztech.cachecleaner;

import android.content.Context;
import android.content.pm.PackageManager;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import rikka.shizuku.Shizuku;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class CleanWorker extends Worker {
    public CleanWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull @Override
    public Result doWork() {
        if (!Shizuku.pingBinder()) return Result.retry();
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return Result.failure();

        try {
            Process process = Shizuku.newProcess(new String[]{"sh", "-c", "pm trim-caches 999G"}, null, null);
            int code = process.waitFor();
            String result = code == 0
                    ? "Đã gửi lệnh dọn cache cho Android."
                    : "Lệnh dọn cache trả mã lỗi " + code;
            getApplicationContext().getSharedPreferences("pyz_cache", 0).edit()
                    .putLong("last_run", System.currentTimeMillis())
                    .putString("last_result", result).apply();
            return code == 0 ? Result.success() : Result.retry();
        } catch (Exception e) {
            getApplicationContext().getSharedPreferences("pyz_cache", 0).edit()
                    .putString("last_result", "Lỗi: " + e.getMessage()).apply();
            return Result.retry();
        }
    }
}
