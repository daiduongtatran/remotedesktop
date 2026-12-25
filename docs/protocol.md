# Giao thức Remote Desktop

Cài đặt hằng số và hàm đọc/ghi: `shared/src/common/Protocol.java`.

## 1. Quy ước chung
- TCP cổng **5000**, dùng `DataInputStream` / `DataOutputStream`, thứ tự byte **big-endian**.
- Mỗi gói tin = **1 byte mã lệnh** + dữ liệu theo sau (có thể không có).
- Chuỗi dùng `writeUTF`/`readUTF` (tối đa 65535 byte). `boolean`: 1 byte (`true` = nhấn, `false` = nhả).
- Một kết nối TCP = một phiên; server nhận nhiều client, mỗi client một thread.

## 2. Bảng mã lệnh

| Lệnh        | Byte | Chiều gửi        | Dữ liệu (theo thứ tự)                                        |
|-------------|------|------------------|--------------------------------------------------------------|
| AUTH        | 1    | client → server  | `UTF` mật khẩu                                               |
| AUTH_OK     | 2    | server → client  | `int` width, `int` height (kích thước màn hình server)       |
| AUTH_FAIL   | 3    | server → client  | (không có); server đóng kết nối sau đó                       |
| FRAME       | 4    | server → client  | `int` độ dài, `byte[độ dài]` ảnh JPEG                        |
| MOUSE_MOVE  | 5    | client → server  | `float` x, `float` y (tỉ lệ 0..1 so với kích thước màn hình) |
| MOUSE_CLICK | 6    | client → server  | `byte` nút (1 trái, 2 giữa, 3 phải), `boolean` nhấn/nhả      |
| MOUSE_WHEEL | 7    | client → server  | `int` số nấc (âm = cuộn lên, dương = cuộn xuống)             |
| KEY         | 8    | client → server  | `int` mã phím `KeyEvent.VK_*`, `boolean` nhấn/nhả            |
| DISCONNECT  | 9    | hai chiều        | (không có); bên nhận đóng kết nối                            |
| HELLO       | 10   | client → server  | (không có); server trả `NOTICE` chào kèm tên máy             |
| SYSTEM      | 11   | client → server  | `byte` hành động (1 tắt máy sau 15 giây, 2 hủy tắt máy, 3 tắt màn hình) |
| NOTICE      | 12   | server → client  | `UTF` thông báo; chỉ gửi để trả lời `HELLO` hoặc `SYSTEM`    |
| CURSOR_ON   | 13   | client → server  | (không có); xin server gửi vị trí con trỏ, thay cho việc vẽ con trỏ vào ảnh |
| CURSOR      | 14   | server → client  | `float` x, `float` y (0..1); chỉ gửi sau `CURSOR_ON`, khi chuột trên máy tính di chuyển |
| FRAME_ACK   | 15   | client → server  | (không có); báo đã nhận xong một `FRAME`/`FRAME_DELTA`. Server chỉ để tối đa 2 ảnh chưa được báo nhận và đo RTT để đổi chất lượng; client không gửi thì server chạy như cũ |
| FRAME_DELTA | 16   | server → client  | `int` n, rồi n lần {`short` x, `short` y, `int` độ dài, JPEG}: chỉ các vùng ảnh thay đổi, vẽ đè lên ảnh đầy đủ hiện tại. Chỉ gửi cho client đã gửi `FRAME_ACK` |

## 3. Bắt tay (đăng nhập)
1. Client mở TCP tới server, gửi `AUTH` + mật khẩu.
2. Server đúng mật khẩu → `AUTH_OK` + `width` + `height`; sai → `AUTH_FAIL` rồi đóng kết nối.
3. Sau `AUTH_OK`, server bắt đầu gửi `FRAME` liên tục; client có thể gửi lệnh chuột/phím.

## 4. Khung hình và lệnh
- `FRAME`: ảnh JPEG nén, client giải mã và vẽ lên cửa sổ/ImageView.
- Tọa độ chuột là tỉ lệ 0..1: server đổi thành pixel `x * width`, `y * height`, nên không phụ thuộc độ phân giải hay kích thước cửa sổ client.
- Luồng gửi `FRAME` và luồng nhận lệnh của server chạy song song. Hai luồng cùng ghi vào `DataOutputStream` của server (luồng gửi màn hình ghi `FRAME`, luồng nhận lệnh ghi `NOTICE`), nên mỗi gói tin được ghi trong khối `synchronized (out)`.

## 5. Mã phím (quan trọng với Android)
Mã phím trong `KEY` là **mã `java.awt.event.KeyEvent.VK_*`**. Mã phím Android (`android.view.KeyEvent.KEYCODE_*`) **khác** AWT, nên Android phải **đổi sang VK_\* của AWT trước khi gửi** (ví dụ `KEYCODE_A` = 29 → `VK_A` = 65). Android không có java.awt nên cần bảng ánh xạ riêng với hằng số số nguyên.

## 6. UDP discovery (cổng 5001)
- Client broadcast chuỗi `RD_DISCOVER` tới `255.255.255.255:5001`.
- Server đang bật chế độ "Cho phép điều khiển" trả (unicast về địa chỉ gửi) chuỗi `RD_HERE|tênMáy|cổngTCP`, ví dụ `RD_HERE|PC-LAB01|5000`.
- Client lấy **IP từ gói tin nhận được**, không nằm trong nội dung chuỗi.

## 7. Sơ đồ tuần tự

### 7.1 Tìm máy
```
Client                                   Server
  |--- UDP broadcast "RD_DISCOVER" ------->|   (255.255.255.255:5001)
  |<-- UDP "RD_HERE|tênMáy|5000" ----------|   (unicast về client)
  |  lấy IP từ gói tin, hiện danh sách     |
```

### 7.2 Đăng nhập
```
Client                                   Server
  |=== TCP connect :5000 ================>|
  |--- AUTH, UTF(mật khẩu) --------------->|
  |                                        | kiểm tra mật khẩu
  |<-- AUTH_OK, int w, int h --------------|   (đúng)
  |   hoặc                                 |
  |<-- AUTH_FAIL --------------------------|   (sai) -> server đóng kết nối
```

### 7.3 Phiên điều khiển
```
Client                                   Server
  |<-- FRAME, int len, JPEG ---------------|  luồng gửi màn hình
  |<-- FRAME, int len, JPEG ---------------|  (lặp liên tục)
  |--- MOUSE_MOVE, x, y ------------------>|  luồng nhận lệnh
  |--- MOUSE_CLICK, nút, nhấn ------------>|  (Robot thực thi)
  |--- MOUSE_WHEEL, nấc ------------------>|
  |--- KEY, VK, nhấn/nhả ----------------->|
  |--- DISCONNECT ------------------------>|  -> server đóng kết nối
```
