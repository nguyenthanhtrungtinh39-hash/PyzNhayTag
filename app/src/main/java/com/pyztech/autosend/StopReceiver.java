package com.pyztech.autosend;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class StopReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        AutoService s = AutoService.instance;
        if (s != null) s.requestStop("Đã dừng (từ thông báo)");
    }
}
