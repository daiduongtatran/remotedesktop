# CLAUDE.md

## Đề tài
"Xây dựng hệ thống Remote Desktop điều khiển máy tính từ xa qua mạng LAN trên nền tảng máy tính và
Android, sử dụng Java Socket (TCP/UDP), Java Swing và Android SDK." Tiểu luận môn Lập trình mạng, làm nhóm.

## Kiến trúc
- App máy tính gộp server + client trong 1 app (kiểu UltraViewer): nửa trái "Cho phép điều khiển", nửa phải "Điều khiển máy khác".
- App Android chỉ làm client điều khiển.
- Dùng chung giao thức trong package `common` (Android copy/tham chiếu cùng code).

## Mạng
- TCP cổng 5000: xác thực mật khẩu, lệnh chuột/phím, ảnh màn hình (JPEG nén).
- UDP broadcast cổng 5001: chỉ để tự tìm máy trong LAN.
- Tọa độ chuột gửi dạng tỉ lệ 0..1, không phụ thuộc độ phân giải.
- Đa luồng: luồng gửi màn hình và luồng nhận lệnh chạy song song; mỗi client 1 thread.
- Demo trên mạng LAN thật (nhiều máy chung Wi-Fi/hotspot), không demo localhost.
  Qua Internet thì dùng Radmin VPN/ZeroTier, không viết relay server.

## Quy ước
- Chỉ dùng JDK thuần, không thư viện ngoài; code sạch; thông báo người dùng bằng tiếng Việt.
- Android dùng Java (không Kotlin); mọi thao tác socket chạy ngoài UI thread.
- Mọi file UTF-8, `package` khớp thư mục.
- Chỉ dùng cú pháp Java 17 (build với `--release 17`), vì code `common/` dùng chung với Android; `common/` không dùng `java.awt`.

## Lệnh
- Build: `desktop\build.bat`
- Chạy: `desktop\run.bat`
