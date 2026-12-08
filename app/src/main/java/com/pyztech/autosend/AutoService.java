package com.pyztech.autosend;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class AutoService extends AccessibilityService {

    static volatile AutoService instance;
    static volatile String status = "Chưa chạy";

    private static final String CHANNEL = "pyz_autosend";

    private volatile boolean stopFlag = true;
    private volatile String stopReason = null;
    private Thread worker;
    private PowerManager.WakeLock wakeLock;
    private final Random rnd = new Random();

    // ---------- Service lifecycle ----------

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        status = "Sẵn sàng";
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent intent) {
        requestStop("Dịch vụ Accessibility đã tắt");
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    // ---------- Public controls ----------

    synchronized void begin() {
        if (worker != null && worker.isAlive()) {
            status = "Đang chạy rồi";
            return;
        }
        stopFlag = false;
        stopReason = null;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                runSession();
            }
        }, "pyz-worker");
        worker.start();
    }

    void requestStop(String why) {
        stopReason = why;
        stopFlag = true;
        status = why;
        Thread w = worker;
        if (w != null && w != Thread.currentThread()) w.interrupt();
    }

    // ---------- Main loop ----------

    private void runSession() {
        SharedPreferences sp = getSharedPreferences("cfg", 0);
        final int charMs = clamp(sp.getInt("charMs", 30), 10, 300);
        final int waitMs = clamp(sp.getInt("waitMs", 1500), 200, 10000);
        final int intervalSec = clamp(sp.getInt("intervalSec", 5), 0, 86400);
        final int jitter = clamp(sp.getInt("jitter", 0), 0, 50);
        final int fromH = clamp(sp.getInt("fromH", 0), 0, 23);
        final int toH = clamp(sp.getInt("toH", 24), 1, 24);
        final boolean autoSend = sp.getBoolean("autoSend", true);
        final boolean loop = sp.getBoolean("loop", false);
        final boolean screenOn = sp.getBoolean("screenOn", true);
        String uriStr = sp.getString("uri", "");

        if (uriStr.isEmpty()) {
            finish("Chưa chọn file TXT");
            return;
        }
        Uri uri = Uri.parse(uriStr);
        int nextLine = Math.max(1, sp.getInt("nextLine", 1));

        acquireLock(screenOn);
        postOngoing();
        int sentTotal = 0;
        try {
            status = "Chờ bạn mở app chat và chạm vào ô nhập tin nhắn…";
            AccessibilityNodeInfo field = waitForFirstField(180000);
            if (field == null) {
                finish("Hết 3 phút mà chưa thấy ô nhập tin nhắn. Bấm BẮT ĐẦU lại.");
                return;
            }
            String targetPkg = String.valueOf(field.getPackageName());

            while (!stopFlag) {
                int sentThisPass = 0;
                int lineNo = 0;
                BufferedReader r = open(uri);
                try {
                    String line;
                    while (!stopFlag && (line = r.readLine()) != null) {
                        lineNo++;
                        if (lineNo == 1 && line.length() > 0 && line.charAt(0) == '\uFEFF') {
                            line = line.substring(1);
                        }
                        if (lineNo < nextLine) continue;
                        if (line.trim().isEmpty()) {
                            nextLine = lineNo + 1;
                            continue;
                        }

                        waitActiveHours(fromH, toH);

                        field = ensureField(targetPkg);
                        if (field == null) {
                            finish("Mất ô nhập tin nhắn quá 10 phút, đã dừng ở dòng " + lineNo);
                            return;
                        }

                        status = "Đang gõ dòng " + lineNo;
                        String err = typeLine(field, line, charMs);
                        if (err != null) {
                            finish(err + " (dòng " + lineNo + ")");
                            return;
                        }

                        if (autoSend) {
                            String e2 = sendAndConfirm(field, line, waitMs);
                            if (e2 != null) {
                                finish(e2 + " (dòng " + lineNo + ")");
                                return;
                            }
                        } else {
                            status = "Chờ bạn bấm gửi dòng " + lineNo + "…";
                            if (!waitUserSent(field, line, 600000)) {
                                finish("Quá 10 phút chưa thấy bạn gửi dòng " + lineNo);
                                return;
                            }
                        }

                        nextLine = lineNo + 1;
                        sp.edit().putInt("nextLine", nextLine).apply();
                        sentThisPass++;
                        sentTotal++;
                        sleepInterval(intervalSec, jitter, lineNo);
                    }
                } finally {
                    try { r.close(); } catch (Exception ignore) { }
                }

                if (stopFlag) break;
                if (!loop || sentThisPass == 0) break;
                nextLine = 1;
                sp.edit().putInt("nextLine", 1).apply();
            }

            if (stopFlag) {
                finish(stopReason != null ? stopReason : "Đã dừng");
            } else if (sentTotal == 0) {
                finish("Không còn dòng nào để gửi (đã tới cuối file). Bấm 'Về dòng 1' rồi chạy lại.");
            } else {
                finish("Xong, đã gửi " + sentTotal + " dòng");
            }
        } catch (InterruptedException e) {
            finish(stopReason != null ? stopReason : "Đã dừng");
        } catch (Throwable t) {
            finish("Lỗi: " + t);
        }
    }

    // ---------- Finding the text field ----------

    private AccessibilityNodeInfo waitForFirstField(long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!stopFlag && System.currentTimeMillis() < end) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && root.getPackageName() != null
                    && !getPackageName().contentEquals(root.getPackageName())) {
                AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                if (f != null && f.isEditable()) return f;
            }
            Thread.sleep(500);
        }
        if (stopFlag) throw new InterruptedException();
        return null;
    }

    private AccessibilityNodeInfo ensureField(String pkg) throws InterruptedException {
        long end = System.currentTimeMillis() + 600000;
        while (!stopFlag && System.currentTimeMillis() < end) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && root.getPackageName() != null && pkg.contentEquals(root.getPackageName())) {
                AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                if (f != null && f.isEditable()) return f;
                AccessibilityNodeInfo e = firstEditable(root);
                if (e != null) {
                    e.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    e.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    Thread.sleep(400);
                    root = getRootInActiveWindow();
                    if (root != null) {
                        f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                        if (f != null && f.isEditable()) return f;
                    }
                }
            }
            status = "Đang chờ quay lại app chat…";
            Thread.sleep(3000);
        }
        if (stopFlag) throw new InterruptedException();
        return null;
    }

    private AccessibilityNodeInfo firstEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable() && n.isVisibleToUser()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = firstEditable(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    // ---------- Typing ----------

    private String typeLine(AccessibilityNodeInfo field, String line, int charMs) throws InterruptedException {
        field.refresh();
        StringBuilder sb = new StringBuilder();
        try {
            int i = 0;
            while (i < line.length()) {
                if (stopFlag) throw new InterruptedException();
                int cp = line.codePointAt(i);
                int n = Character.charCount(cp);
                sb.append(line, i, i + n);
                i += n;
                if (!setText(field, sb.toString())) {
                    field.refresh();
                    if (!setText(field, sb.toString())) return "Không gõ được chữ vào ô nhập";
                }
                Thread.sleep(charMs);
            }
        } catch (InterruptedException e) {
            try { setText(field, ""); } catch (Throwable ignore) { }
            throw e;
        }
        Thread.sleep(150);
        field.refresh();
        CharSequence t = field.getText();
        if (t == null || !norm(t.toString()).equals(norm(line))) {
            return "Chữ trong ô nhập không khớp với dòng cần gõ";
        }
        return null;
    }

    private boolean setText(AccessibilityNodeInfo n, CharSequence text) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    // ---------- Sending ----------

    /** Returns null on confirmed success, otherwise an error message. Never retries after an uncertain click. */
    private String sendAndConfirm(AccessibilityNodeInfo field, String line, int waitMs) throws InterruptedException {
        Thread.sleep(300);
        for (int method = 0; method < 3; method++) {
            if (stopFlag) throw new InterruptedException();
            boolean did = false;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (method == 0 && root != null) {
                did = clickNode(findSendByLabel(root));
            } else if (method == 1 && root != null) {
                did = clickNode(findSendByPosition(root, field));
            } else if (method == 2 && Build.VERSION.SDK_INT >= 30) {
                did = field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            }
            if (!did) continue;

            long t0 = System.currentTimeMillis();
            while (System.currentTimeMillis() - t0 < 3500) {
                Thread.sleep(250);
                field.refresh();
                CharSequence t = field.getText();
                if (t == null || !norm(t.toString()).equals(norm(line))) {
                    Thread.sleep(waitMs);
                    return null;
                }
            }
            return "Đã bấm gửi nhưng ô nhập chưa đổi, không chắc đã gửi nên dừng để tránh gửi trùng";
        }
        return "Không tìm thấy nút gửi";
    }

    private boolean clickNode(AccessibilityNodeInfo n) {
        return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private AccessibilityNodeInfo findSendByLabel(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isVisibleToUser() && n.isEnabled() && !n.isEditable()) {
            StringBuilder lb = new StringBuilder();
            if (n.getContentDescription() != null) lb.append(n.getContentDescription()).append(' ');
            if (n.getViewIdResourceName() != null) lb.append(n.getViewIdResourceName()).append(' ');
            CharSequence cls = n.getClassName();
            if (cls != null && cls.toString().contains("Button") && n.getText() != null) {
                lb.append(n.getText());
            }
            String label = Normalizer.normalize(lb.toString(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
            boolean match = label.contains("send") || label.contains("gửi") || label.contains("submit");
            boolean bad = label.contains("sender") || label.contains("đã gửi") || label.contains("sent");
            if (match && !bad) {
                AccessibilityNodeInfo c = clickableSelfOrParent(n);
                if (c != null) return c;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findSendByLabel(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private AccessibilityNodeInfo clickableSelfOrParent(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int i = 0; i < 4 && cur != null; i++) {
            if (cur.isClickable()) return cur;
            cur = cur.getParent();
        }
        return null;
    }

    /** Fallback: the right-most small clickable control in the same row as the text field. */
    private AccessibilityNodeInfo findSendByPosition(AccessibilityNodeInfo root, AccessibilityNodeInfo field) {
        Rect fb = new Rect();
        field.getBoundsInScreen(fb);
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectClickable(root, all);
        AccessibilityNodeInfo best = null;
        int bestRight = -1;
        Rect b = new Rect();
        for (AccessibilityNodeInfo c : all) {
            c.getBoundsInScreen(b);
            if (b.width() <= 0 || b.height() <= 0) continue;
            if (b.width() > fb.width() / 2) continue;
            int cy = b.centerY();
            if (cy < fb.top || cy > fb.bottom) continue;
            if (b.centerX() <= fb.centerX()) continue;
            if (b.right > bestRight) {
                bestRight = b.right;
                best = c;
            }
        }
        return best;
    }

    private void collectClickable(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null) return;
        if (n.isClickable() && n.isEnabled() && n.isVisibleToUser()) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collectClickable(n.getChild(i), out);
    }

    private boolean waitUserSent(AccessibilityNodeInfo field, String line, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!stopFlag && System.currentTimeMillis() < end) {
            Thread.sleep(500);
            field.refresh();
            CharSequence t = field.getText();
            if (t == null || !norm(t.toString()).equals(norm(line))) return true;
        }
        if (stopFlag) throw new InterruptedException();
        return false;
    }

    // ---------- Timing ----------

    private void sleepInterval(int sec, int jitterPct, int lineNo) throws InterruptedException {
        long ms = sec * 1000L;
        if (jitterPct > 0 && ms > 0) {
            double f = 1.0 + ((rnd.nextDouble() * 2 - 1) * jitterPct / 100.0);
            ms = Math.max(0L, (long) (ms * f));
        }
        long end = System.currentTimeMillis() + ms;
        while (true) {
            if (stopFlag) throw new InterruptedException();
            long left = end - System.currentTimeMillis();
            if (left <= 0) break;
            status = "Đã gửi dòng " + lineNo + ". Dòng kế tiếp sau " + fmt(left / 1000) + "…";
            Thread.sleep(Math.min(left, 1000L));
        }
    }

    private void waitActiveHours(int from, int to) throws InterruptedException {
        if (from == to || (from == 0 && to >= 24)) return;
        while (true) {
            if (stopFlag) throw new InterruptedException();
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            boolean in = from < to ? (h >= from && h < to) : (h >= from || h < to);
            if (in) return;
            status = "Ngoài giờ hoạt động (" + from + "h–" + to + "h), đang chờ…";
            Thread.sleep(30000);
        }
    }

    private String fmt(long s) {
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long x = s % 60;
        if (h > 0) return h + "g " + m + "p " + x + "s";
        if (m > 0) return m + "p " + x + "s";
        return x + "s";
    }

    // ---------- Helpers ----------

    private BufferedReader open(Uri uri) throws IOException {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Không mở được file. Hãy chọn lại file TXT.");
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 65536);
    }

    private static String norm(String s) {
        return s.replace("\r", "").trim();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // ---------- Wake lock & notifications ----------

    @SuppressWarnings("deprecation")
    private void acquireLock(boolean screenOn) {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            int flags = screenOn
                    ? (PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP)
                    : PowerManager.PARTIAL_WAKE_LOCK;
            wakeLock = pm.newWakeLock(flags, "pyz:autosend");
            wakeLock.acquire(24L * 3600L * 1000L);
        } catch (Throwable ignore) { }
    }

    private void releaseLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignore) { }
        wakeLock = null;
    }

    private NotificationManager nm() {
        return (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private Notification.Builder builder() {
        if (Build.VERSION.SDK_INT >= 26) {
            nm().createNotificationChannel(
                    new NotificationChannel(CHANNEL, "Pyz AutoSend", NotificationManager.IMPORTANCE_LOW));
            return new Notification.Builder(this, CHANNEL);
        }
        return new Notification.Builder(this);
    }

    @SuppressWarnings("deprecation")
    private void postOngoing() {
        try {
            PendingIntent pi = PendingIntent.getBroadcast(this, 0,
                    new Intent(this, StopReceiver.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = builder()
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentTitle("Pyz AutoSend đang chạy")
                    .setContentText("Bấm DỪNG để dừng ngay")
                    .setOngoing(true)
                    .addAction(android.R.drawable.ic_media_pause, "DỪNG", pi)
                    .build();
            nm().notify(1, n);
        } catch (Throwable ignore) { }
    }

    private void finish(String msg) {
        status = msg;
        releaseLock();
        try {
            nm().cancel(1);
            Notification n = builder()
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Pyz AutoSend")
                    .setContentText(msg)
                    .setAutoCancel(true)
                    .build();
            nm().notify(2, n);
        } catch (Throwable ignore) { }
    }
}
