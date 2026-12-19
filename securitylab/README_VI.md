# Android Security Lab (demo minh bạch)

Project Kotlin minh họa hai cơ chế Android trong AVD/lab do bạn kiểm soát:

- Overlay chỉ xuất hiện sau thao tác bấm nút trong app và chỉ khi người dùng đã cấp quyền hiển thị trên ứng dụng khác.
- Broadcast `BOOT_COMPLETED` chỉ ghi log và gửi thông báo mời mở app; không tự bật overlay, không khởi chạy dịch vụ nền dai dẳng.

## Build APK

Mở GitHub Actions và chạy workflow **Build Android Security Lab APK**, hoặc push thay đổi trong thư mục `securitylab/`. APK debug được tải ở phần Artifacts của lần chạy workflow.

## Cấp quyền overlay

Mở app → **Open overlay permission settings** → bật quyền cho Android Security Lab → quay lại app → **Show demo overlay**. Thu hồi quyền trong cùng trang Settings.

## Kiểm tra bằng ADB

```sh
adb shell cmd appops get com.example.securitylab SYSTEM_ALERT_WINDOW
adb shell dumpsys package com.example.securitylab
adb shell pidof com.example.securitylab
adb shell dumpsys activity processes
adb shell dumpsys window
adb logcat -s SecurityLab:I
adb reboot
```

Để thu hồi quyền overlay:
```sh
adb shell cmd appops set com.example.securitylab SYSTEM_ALERT_WINDOW ignore
```

Android 13+ có thể yêu cầu quyền thông báo riêng; người dùng có thể kiểm soát thông báo trong Settings. `RECEIVE_BOOT_COMPLETED` không đồng nghĩa với quyền chạy nền liên tục.
