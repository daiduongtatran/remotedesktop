# Remote Desktop qua mạng LAN

Tiểu luận môn Lập trình mạng (làm nhóm): **Xây dựng hệ thống Remote Desktop điều khiển máy tính từ xa
qua mạng LAN trên nền tảng máy tính và Android, sử dụng Java Socket (TCP/UDP), Java Swing và Android SDK.**

## Tính năng
- Một app máy tính gộp cả hai vai trò: nửa trái **Cho phép điều khiển** (server), nửa phải **Điều khiển máy khác** (client).
- App Android đóng vai trò client điều khiển máy tính.
- Xem màn hình máy kia theo thời gian thực, điều khiển chuột và bàn phím (kể cả phím Windows, Alt+Tab trên client máy tính).
- Tự tìm máy trong LAN (UDP broadcast) hoặc nhập IP; đăng nhập bằng mật khẩu.
- Máy được điều khiển hiện viền đỏ quanh màn hình và báo số máy đang kết nối.
- Android: nút nổi (kiểu AssistiveTouch) với **Mở điều khiển** (touchpad + bàn phím Windows), **Tắt màn hình**,
  **Tắt máy tính** (có 15 giây để hủy) và **Ngắt kết nối**; hỗ trợ xoay ngang.

## Mạng
| Cổng | Giao thức | Việc |
|------|-----------|------|
| 5000 | TCP | Xác thực, lệnh chuột/phím, ảnh màn hình (JPEG), vị trí con trỏ |
| 5001 | UDP | Broadcast để tìm máy trong LAN |

Tọa độ chuột gửi dạng tỉ lệ 0..1 nên không phụ thuộc độ phân giải. Mô tả chi tiết gói tin: [`docs/protocol.md`](docs/protocol.md).
Hai máy phải cùng mạng LAN/Wi-Fi. Qua Internet thì dùng Radmin VPN hoặc ZeroTier (không có relay server).

## Chạy app máy tính
Cần JDK 17 trở lên, không dùng thư viện ngoài. Muốn bắt được phím Windows/Alt+Tab trên client thì dùng **JDK 22 trở lên**
(không có thì app vẫn chạy, chỉ thiếu phần này).

    desktop\build.bat
    desktop\run.bat

Đóng gói để chép sang máy khác: `desktop\package.bat`, rồi chép thư mục `desktop\dist` và chạy `Chay.bat`
(`MoFirewall.bat` mở cổng tường lửa, chạy bằng quyền Administrator).

Mỗi máy cần mở tường lửa cổng TCP 5000 và UDP 5001 (chỉ cho mạng nội bộ), ví dụ trong CMD quyền Administrator:

    netsh advfirewall firewall add rule name="Remote Desktop TCP" dir=in action=allow protocol=TCP localport=5000 remoteip=localsubnet
    netsh advfirewall firewall add rule name="Remote Desktop UDP" dir=in action=allow protocol=UDP localport=5001 remoteip=localsubnet

## Dùng app Android
APK bản mới nhất: `RemoteDesktop-v1.6.apk` (Android 7.0 trở lên).

1. Trên máy tính: chạy app, đặt mật khẩu, bật **Cho phép điều khiển**.
2. Điện thoại chung Wi-Fi với máy tính, mở app, bấm **Tìm máy trong LAN** hoặc nhập IP và mật khẩu, rồi **Kết nối**.
3. Chạm vào màn hình để click, giữ để chuột phải, kéo để kéo thả, hai ngón để cuộn.
4. Bấm nút nổi, chọn **Mở điều khiển** để dùng touchpad (vuốt di chuột, chạm = click trái, hai ngón chạm = click phải,
   hai ngón vuốt dọc = cuộn) cùng bàn phím ở dưới.

Build lại APK: `cd android` rồi `gradlew assembleDebug` (hoặc mở thư mục `android/` bằng Android Studio).
Cần JDK mà Gradle dùng được; nếu báo thiếu `jlink` thì đặt `JAVA_HOME` về một JDK đầy đủ.

## Cấu trúc
- `shared/`: mã dùng chung giữa máy tính và Android (`src/common/Protocol.java`)
- `desktop/`: app máy tính (gộp server + client): `src/common`, `src/server`, `src/client`, `src/app`, `native/winhook` (hook phím Windows, Java 22)
- `android/`: app Android (client điều khiển), mở bằng Android Studio
- `docs/`: tài liệu, `protocol.md`

## Ghi chú kỹ thuật
- Đa luồng: server mỗi client một luồng nhận lệnh; luồng chụp màn hình và luồng nén/gửi ảnh chạy song song
  để ảnh luôn mới nhất; ảnh không đổi thì không gửi. Client Android chỉ làm việc mạng ngoài luồng giao diện.
- Client máy tính nhận ảnh nét (1920px); điện thoại nhận ảnh nhỏ hơn (1280px) cho nhẹ.
- Con trỏ trên Android do điện thoại tự vẽ, vị trí thật được máy tính gửi riêng nên di chuyển mượt.
