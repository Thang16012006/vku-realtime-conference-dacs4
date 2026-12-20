# HỆ THỐNG MÁY CHỦ WEB SERVER HỖ TRỢ HỘI THẢO TRỰC TUYẾN THỜI GIAN THỰC (VKU REAL-TIME CONFERENCE)
### Đồ án Cơ sở 4 • Ngành Công nghệ Thông tin • Khoa Khoa học Máy tính
### Trường Đại học Công nghệ Thông tin và Truyền thông Việt - Hàn (VKU)

---

## 📖 GIỚI THIỆU TỔNG QUAN

Dự án hiện thực hóa trọn vẹn giải pháp **Hội thảo trực tuyến thời gian thực (Web & Video Conference)** trên nền tảng **Java thuần**, kết hợp sức mạnh của 3 giao thức mạng cốt lõi:
1. **Web Server HTTP (Cổng 8080):** Phục vụ giao diện Bảng điều khiển quản trị (Dashboard) và hệ thống RESTful API cấp phát phòng họp, xác thực Token bảo mật, hỗ trợ chia sẻ tệp tin tài liệu và có cơ chế chống tấn công Path Traversal.
2. **Kênh Điều khiển & Báo hiệu TCP (Cổng 8888):** Duy trì kết nối tin cậy (Persistent Stream), điều phối phiên họp, quản lý hiện diện (Join/Leave), chat văn bản tích hợp dịch song ngữ tự động (Anh - Việt), chia sẻ màn hình trình chiếu và quyền điều khiển Chủ tọa (Mute All / Kick).
3. **Kênh Đa phương tiện UDP (Cổng 9999):** Thu âm từ Microphone qua `Java Sound API`, đóng gói nhị phân siêu nhẹ và phát tán thời gian thực (Audio Relay) với độ trễ < 100ms, tích hợp bộ đệm chống rung giật **Jitter Buffer**.

---

## 🛠 YÊU CẦU MÔI TRƯỜNG & HỆ THỐNG

* **Hệ điều hành:** Windows 10/11, Linux (Ubuntu/Debian) hoặc macOS.
* **Java Development Kit (JDK):** Java 21 LTS trở lên (`java -version`).
* **Apache Maven:** Phiên bản 3.8.0 trở lên (`mvn -version`).
* **Phần cứng đề xuất:**
  * CPU: Dual-Core 2.0 GHz trở lên.
  * RAM: Tối thiểu 2 GB trống.
  * Thiết bị ngoại vi: Có Microphone và Loa/Tai nghe hoạt động tốt.

---

## 🚀 HƯỚNG DẪN BIÊN DỊCH VÀ KHỞI CHẠY

### 1. Biên dịch dự án (Build Fat JAR)
Mở cửa sổ dòng lệnh tại thư mục gốc của đồ án và chạy:
```bash
mvn clean package
```
Kết quả sau khi build thành công: File `target/vku-online-conference-1.0.0.jar` (~1.87 MB) chứa toàn bộ mã nguồn và thư viện phụ thuộc (`flatlaf`, `gson`).

---

### 2. Khởi chạy Máy chủ (Server)
#### Cách 1: Sử dụng Script tạo sẵn (Windows)
* Nhấp đúp vào tệp **`run-server.bat`** (Tự động kiểm tra file jar, tự build nếu thiếu và mở Server Dashboard).

#### Cách 2: Dòng lệnh thủ công
```bash
# Khởi chạy giao diện Server Dashboard (Swing FlatLaf):
java -jar target/vku-online-conference-1.0.0.jar

# (Tùy chọn) Chạy Server ở chế độ nền / dòng lệnh không cần màn hình (CLI/Headless):
java -jar target/vku-online-conference-1.0.0.jar --cli
```

#### Truy cập Web Dashboard quản trị:
Khi Server đang chạy, mở trình duyệt web bất kỳ và truy cập:
👉 **`http://localhost:8080/dashboard.html`**

---

### 3. Khởi chạy Máy khách (Client)
#### Cách 1: Sử dụng Script tạo sẵn
* Nhấp đúp vào tệp **`run-client.bat`** (Có thể mở nhiều cửa sổ Client cùng lúc để giả lập nhiều thành viên).

#### Cách 2: Dòng lệnh thủ công
```bash
java -cp target/vku-online-conference-1.0.0.jar vn.vku.dacs4.client.ClientMain
```

---

## 🌐 HƯỚNG DẪN CẤU HÌNH KẾT NỐI MẠNG LAN (NHIỀU MÁY TÍNH THỰC TẾ)

Để 2 hoặc nhiều máy tính trong cùng mạng Wi-Fi/LAN có thể họp trực tuyến với nhau:

### Bước 1: Lấy địa chỉ IP của máy Server
Trên máy tính chạy Server, mở Terminal/PowerShell và gõ:
* **Windows:** `ipconfig` $\rightarrow$ Tìm dòng `IPv4 Address` (ví dụ: `192.168.1.15`).
* **Linux/Mac:** `ip a` hoặc `ifconfig`.

### Bước 2: Mở tường lửa (Windows Firewall) trên máy Server
Chạy lệnh PowerShell sau với quyền **Administrator** trên máy Server để mở thông 3 cổng mạng:
```powershell
New-NetFirewallRule -DisplayName "VKU Conference HTTP" -Direction Inbound -LocalPort 8080 -Protocol TCP -Action Allow
New-NetFirewallRule -DisplayName "VKU Conference TCP" -Direction Inbound -LocalPort 8888 -Protocol TCP -Action Allow
New-NetFirewallRule -DisplayName "VKU Conference UDP" -Direction Inbound -LocalPort 9999 -Protocol UDP -Action Allow
```
*(Hoặc vào Control Panel $\rightarrow$ Windows Defender Firewall $\rightarrow$ Cho phép ứng dụng Java chạy qua mạng Private).*

### Bước 3: Kết nối từ các máy Client
Trên các máy tính khác trong mạng LAN:
1. Mở ứng dụng Client qua `run-client.bat`.
2. Tại màn hình Sảnh chờ (Lobby), điền:
   * **Máy chủ IP:** Nhập địa chỉ IP của máy Server (ví dụ: `192.168.1.15`).
   * **Cổng Web HTTP:** `8080`.
   * **Tên của bạn:** Nhập tên hiển thị (ví dụ: `Phạm Văn Thắng`).
3. Chọn phòng hoặc nhập mã phòng (Room ID) để tham gia họp!

---

## ⚙️ CẤU HÌNH HỆ THỐNG (`config.properties`)

Tệp `config.properties` tại thư mục gốc cho phép tùy chỉnh các thông số kỹ thuật mà không cần biên dịch lại mã nguồn:

```properties
# Địa chỉ lắng nghe (0.0.0.0 = mọi card mạng)
server.host=0.0.0.0

# Các cổng mạng dịch vụ
server.http.port=8080
server.tcp.port=8888
server.udp.port=9999

# Giới hạn kích thước Thread Pool
server.threadpool.core=16
server.threadpool.max=64

# Chuẩn âm thanh thoại (PCM 16kHz, 16-bit, Mono)
audio.sample.rate=16000
audio.chunk.size=640

# Bộ đệm Jitter Buffer (milliseconds)
audio.jitter.buffer.ms=50
```

---

## ❓ XỬ LÝ LỖI THƯỜNG GẶP (TROUBLESHOOTING)

1. **Lỗi `BindException: Address already in use`:**
   * *Nguyên nhân:* Cổng 8080, 8888 hoặc 9999 đang bị phần mềm khác (như Tomcat, Skype, máy chủ ảo) chiếm giữ.
   * *Khắc phục:* Mở `config.properties`, đổi cổng (ví dụ HTTP sang `8088`, TCP sang `8889`, UDP sang `9998`) hoặc tắt ứng dụng đang xung đột cổng.
2. **Lỗi Client không kết nối được tới Server trong mạng LAN:**
   * *Khắc phục:* Kiểm tra xem 2 máy đã kết nối cùng mạng Wi-Fi/Switch chưa (thử `ping 192.168.x.x`). Đảm bảo tường lửa máy Server đã mở cổng theo hướng dẫn ở trên.
3. **Microphone không có tiếng hoặc thanh sóng âm không nhảy:**
   * *Khắc phục:* Bấm nút **"Thử giọng nói"** tại màn hình Sảnh chờ. Kiểm tra quyền truy cập Microphone trong Windows Settings $\rightarrow$ Privacy & Security $\rightarrow$ Microphone (cho phép Desktop Apps truy cập).
4. **Gặp lỗi khi chạy file `.bat`:**
   * *Khắc phục:* Đảm bảo máy tính đã cài đặt JDK 21 và cấu hình biến môi trường `JAVA_HOME`.
