# Remote Desktop qua mạng LAN

Tiểu luận môn Lập trình mạng (làm nhóm): **Xây dựng hệ thống Remote Desktop điều khiển máy tính từ xa
qua mạng LAN trên nền tảng máy tính và Android, sử dụng Java Socket (TCP/UDP), Java Swing và Android SDK.**

## Build / chạy (app máy tính)
Chỉ cần JDK, không dùng thư viện ngoài.

    desktop\build.bat
    desktop\run.bat

## Cấu trúc
- `shared/` — mã dùng chung giữa máy tính và Android (`src/common/Protocol.java`)
- `desktop/` — app máy tính (gộp server + client): `src/common`, `src/server`, `src/client`, `src/app`
- `android/` — app Android (client điều khiển), tạo bằng Android Studio
- `docs/` — báo cáo, sơ đồ, `protocol.md`
