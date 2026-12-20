# KỊCH BẢN THUYẾT TRÌNH DEMO & BỘ CÂU HỎI BẢO VỆ ĐỒ ÁN CƠ SỞ 4
## (DEMO SCRIPT & DEFENSE Q&A - VKU REAL-TIME CONFERENCE)

---

## PHẦN 1: KỊCH BẢN DEMO THỰC TẾ 5 - 7 PHÚT TRƯỚC HỘI ĐỒNG

### Chuẩn bị trước khi vào phòng bảo vệ:
* **Thiết bị 1 (Laptop A - Chủ tọa/Host):** Đã mở sẵn thư mục đồ án, chuẩn bị chạy `run-server.bat`.
* **Thiết bị 2 (Laptop B - Thành viên/Member):** Kết nối chung mạng Wi-Fi hoặc cắm dây LAN chung mạng với Laptop A. Đã biết địa chỉ IP của Laptop A (ví dụ: `192.168.1.15`).

---

### Timeline chi tiết từng phút:

#### Phút 0:00 - 1:00: Khởi động Server & Trình diễn Web Dashboard
* **Thao tác:** Trên Laptop A, nhấp đúp `run-server.bat`. 
* **Lời nói:** 
  > *"Kính thưa quý thầy cô, em xin phép khởi động hệ thống máy chủ hội thảo trực tuyến. Server được xây dựng hoàn toàn bằng Java thuần, lắng nghe đồng thời 3 cổng: Web HTTP 8080, TCP 8888 và UDP 9999. Em mở Bảng điều khiển Web Dashboard tại cổng 8080. Dashboard hiển thị trạng thái Uptime, RAM và số phòng đang hoạt động theo thời gian thực."*

#### Phút 1:00 - 2:30: Tạo phòng họp & Thử nghiệm Micro (Client 1)
* **Thao tác:** Trên Laptop A, chạy `run-client.bat`. Màn hình Sảnh chờ (Lobby) hiện lên. Bấm nút **"Thử giọng nói"** $\rightarrow$ Thanh sóng âm nhảy màu xanh. Nhập tên *"Phạm Văn Thắng"*, tạo phòng *"Hội đồng VKU"* với mã PIN `1234`.
* **Lời nói:**
  > *"Trước khi vào phòng, ứng dụng cung cấp công cụ thử nghiệm Micro bằng Java Sound API để kiểm tra thiết bị phần cứng. Em thực hiện tạo phòng mới qua REST API `POST /api/rooms/create`. Server cấp mã phòng là VKU567 và trả về Token xác thực một lần để thiết lập kết nối TCP tin cậy."*

#### Phút 2:30 - 4:00: Thiết bị 2 tham gia & Đàm thoại âm thanh hai chiều (UDP)
* **Thao tác:** Trên Laptop B, chạy `run-client.bat`. Nhập IP Laptop A, tên *"Hoàng Anh Kiệt"*, mã phòng `VKU567`, PIN `1234` và bấm **"Vào phòng họp ngay"**.
* **Lời nói:**
  > *"Laptop B vừa tham gia phòng họp qua mạng LAN. Ngay lập tức, Server TCP gửi sự kiện `USER_JOINED` để đồng bộ thẻ thành viên trên cả hai máy. Bây giờ em xin phép thử nghiệm tính năng đàm thoại âm thanh trực tiếp qua kênh UDP: Khi em nói từ máy A, máy B phát ra tiếng tức thì mà không hề bị trễ, nhờ luồng UDP PCM 16kHz kết hợp bộ đệm Jitter Buffer duy trì độ trễ dưới 50ms."*

#### Phút 4:00 - 5:30: Demo phím tắt Spacebar, Chat dịch song ngữ & Chia sẻ tệp tin
* **Thao tác:** 
  1. Bấm phím **Spacebar** trên máy A $\rightarrow$ Mic tắt chuyển sang màu đỏ, máy B thẻ của A cũng cập nhật icon đỏ ngay.
  2. Máy B (chọn cờ Mỹ `US`) gõ chat: *"Hello everyone"*. Máy A nhận được tin nhắn kèm dòng dịch tự động: `↳ Bản dịch: Xin chào`.
  3. Bấm nút **📎 (Chia sẻ tệp)** trên máy A, chọn một file tài liệu `baocao.docx`. Máy B lập tức nhận được thông báo tệp mới kèm nút tải về.
* **Lời nói:**
  > *"Hệ thống hỗ trợ thao tác một chạm: người dùng có thể bấm phím cách (Spacebar) để tắt mic nhanh. Khung trò chuyện tích hợp bộ dịch tự động Anh - Việt giúp kết nối các thành viên quốc tế. Đồng thời, tính năng chia sẻ tệp tin trực tiếp qua Web Server HTTP giúp trao đổi slide và báo cáo ngay trong phòng họp."*

#### Phút 5:30 - 7:00: Trình chiếu màn hình, Quyền Chủ tọa & Kết thúc
* **Thao tác:**
  1. Máy A bấm **"🖥 Trình chiếu"** $\rightarrow$ Trên máy B lập tức bật cửa sổ xem màn hình của máy A theo thời gian thực.
  2. Máy A bấm **"Tắt mic tất cả"** $\rightarrow$ Mic máy B lập tức bị khóa.
  3. Máy B bấm **"Rời phòng"** $\rightarrow$ Phòng họp trên máy A cập nhật còn 1 người, log máy chủ ghi nhận sự kiện ngắt kết nối an toàn.
* **Lời nói:**
  > *"Cuối cùng là tính năng trình chiếu màn hình trực tiếp và các công cụ quản trị dành riêng cho Chủ tọa như Tắt mic toàn bộ phòng hoặc Mời thành viên rời phòng. Em xin kết thúc phần demo sản phẩm và sẵn sàng lắng nghe câu hỏi từ Hội đồng."*

---

## PHẦN 2: BỘ CÂU HỎI THƯỜNG GẶP CỦA HỘI ĐỒNG & CÂU TRẢ LỜI MẪU

### Câu 1: Tại sao đồ án lại kết hợp cả TCP và UDP mà không dùng riêng một giao thức?
* **Trả lời:** 
  > *"Dạ thưa thầy/cô, trong mô hình OSI, TCP và UDP có những ưu và nhược điểm hoàn toàn trái ngược nhau. 
  > - **Giao thức TCP** có đặc tính bắt tay 3 bước, kiểm soát tắc nghẽn và tự động truyền lại gói tin lỗi (Retransmission). Đây là lựa chọn lý tưởng cho việc tải trang Web HTTP, thiết lập báo hiệu phòng họp, gửi tin nhắn chat và truyền file tài liệu — những nơi mà dữ liệu bắt buộc phải toàn vẹn 100%, không được mất mát hay đảo lộn thứ tự. Tuy nhiên, nếu dùng TCP cho âm thanh, cơ chế truyền lại sẽ gây ra độ trễ tích lũy (Latency accumulation), khiến cuộc trò chuyện bị trễ vài giây.
  > - Ngược lại, **giao thức UDP** phi kết nối, không có cơ chế truyền lại và kích thước header siêu nhẹ (chỉ 8 bytes so với 20+ bytes của TCP). Đối với âm thanh thoại thời gian thực (VoIP), việc rơi rớt 1-2% gói tin tai người hầu như không nhận ra, nhưng nếu bắt người nghe phải chờ truyền lại thì cuộc hội thoại sẽ bị ngắt quãng. Do đó, việc kết hợp Web HTTP + TCP Signaling + UDP Media Streaming là kiến trúc tối ưu nhất của các phần mềm hội thảo chuyên nghiệp."*

---

### Câu 2: Web Server HTTP trong đồ án tự viết bằng ServerSocket khác gì so với dùng Apache Tomcat hoặc Spring Boot?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, mục tiêu của học phần Đồ án Cơ sở 4 là giúp sinh viên nắm vững bản chất tầng mạng và giao thức HTTP/1.1 ở mức lập trình Socket bậc thấp. 
  > Nếu dùng Spring Boot hay Tomcat, toàn bộ quá trình bắt tay TCP, phân tích Request-Line, bóc tách Header, Content-Length và tạo HTTP Response chuẩn RFC 2616 đều được framework che giấu hoàn toàn.
  > Trong đồ án này, nhóm em tự tay mở `ServerSocket`, tự phân tích từng byte InputStream để hiểu rõ cấu trúc HTTP Request, tự quản lý Thread Pool phục vụ đa luồng, tự cài đặt thuật toán kiểm tra chống tấn công Path Traversal, và tự tạo cấu trúc phản hồi HTTP chuẩn hóa. Qua đó, nhóm hiểu sâu sắc nguyên lý vận hành cốt lõi của một Web Server trong thực tế."*

---

### Câu 3: Kích thước khối âm thanh 640 bytes được tính toán từ đâu? Tại sao không dùng số khác?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, con số 640 bytes được tính toán dựa trên sinh lý thính giác con người và tiêu chuẩn truyền thông VoIP:
  > 1. Định dạng âm thanh thoại chuẩn được chọn là: Tần số lấy mẫu $16.000\text{ Hz}$ (đủ tái tạo rõ ràng toàn bộ dải âm giọng nói người), độ sâu lượng tử hóa $16\text{-bit}$ ($2\text{ bytes/sample}$) và $1\text{ kênh (Mono)}$.
  > 2. Trong 1 giây, dữ liệu âm thanh sinh ra là: $16.000 \times 2 = 32.000\text{ bytes/s}$.
  > 3. Để đạt độ trễ thời gian thực chuẩn viễn thông, mỗi khung âm thanh (Frame) thường có thời lượng là $20\text{ms}$ ($0.02\text{ giây}$).
  > 4. Kích thước một chunk được tính: $32.000\text{ bytes/s} \times 0.02\text{ s} = 640\text{ bytes}$.
  > Nếu chọn chunk quá nhỏ (vd 5ms), số lượng gói tin sẽ quá nhiều (200 gói/s) gây quá tải CPU do xử lý ngắt mạng. Nếu chọn chunk quá lớn (vd 200ms), người nói vừa dứt câu thì 0.2 giây sau máy bên kia mới bắt đầu nhận được, làm tăng độ trễ tương tác."*

---

### Câu 4: Giải thuật Jitter Buffer hoạt động như thế nào trong đồ án?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, trong mạng không dây hoặc mạng LAN tải cao, các gói tin UDP có thể đến đích với khoảng thời gian không đồng đều (Jitter) hoặc bị đảo lộn thứ tự (Out-of-order). 
  > Nếu Client nhận được gói nào phát ngay ra loa gói đó, âm thanh sẽ bị méo tiếng, giật cục hoặc rè.
  > Để khắc phục, nhóm em cài đặt **Jitter Buffer** bằng hàng đợi ưu tiên `PriorityQueue<AudioPacket>`:
  > - Mỗi gói tin gửi đi đều mang một số thứ tự tuần tự `SequenceNumber` tăng dần.
  > - Phía nhận gom các gói vào hàng đợi và giữ lại một độ trễ đệm nhỏ mục tiêu là $50\text{ms}$ (~2 đến 3 gói).
  > - Hàng đợi sẽ tự động sắp xếp lại các gói tin bị đến lộn xộn theo đúng thứ tự ban đầu trước khi đẩy ra `SourceDataLine` để phát.
  > - Nếu có gói tin đến quá muộn so với gói vừa phát, thuật toán sẽ chủ động loại bỏ (Drop) để tránh hiện tượng nói lặp tiếng, đồng thời khống chế hàng đợi tối đa 30 gói để chống hiện tượng tích tụ trễ (Buffer Bloat)."*

---

### Câu 5: Tại sao lại chọn mô hình Audio Relay qua Server trung tâm mà không dùng mạng ngang hàng Peer-to-Peer (P2P Mesh)?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, mô hình P2P Mesh chỉ phù hợp cho cuộc gọi 1-1. Khi số lượng người trong phòng tăng lên $N$ người:
  > - Với P2P Mesh: Mỗi client phải gửi luồng âm thanh đến tất cả $N-1$ người khác, lưu lượng tải tải lên (Upload Bandwidth) tăng theo cấp số nhân $\mathcal{O}(N^2)$, gây nghẽn băng thông đường truyền của client yếu.
  > - Với mô hình **Audio Relay qua Server Trung tâm (SFU/MCU)**: Mỗi client chỉ cần gửi duy nhất 1 luồng dữ liệu lên Server ($\mathcal{O}(1)$), Server đảm nhiệm việc chuyển tiếp gói tin đến các thành viên còn lại trong phòng. Mô hình này giúp tiết kiệm tối đa tài nguyên mạng phía Client, đồng thời giúp Server dễ dàng quản lý phòng họp, ghi âm và kiểm soát quyền Chủ tọa."*

---

### Câu 6: Hệ thống làm thế nào để tránh xung đột luồng (Race Condition) và rò rỉ tài nguyên (Memory/Thread Leak)?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, nhóm em đã áp dụng các kỹ thuật lập trình đồng thời chuẩn trong Java (`java.util.concurrent`):
  > 1. **Cấu trúc dữ liệu Thread-safe:** Toàn bộ danh sách phòng họp, danh sách thành viên và các kết nối TCP đều được quản lý bằng `ConcurrentHashMap` và `CopyOnWriteArrayList` thay cho `HashMap` thông thường để loại bỏ Race Condition khi nhiều client tham gia/rời phòng cùng một mili-giây.
  > 2. **Kiểm soát luồng bằng Thread Pool có giới hạn:** Dùng `ThreadPoolExecutor` với số luồng core và max xác định, kèm hàng đợi chặn `LinkedBlockingQueue` và chính sách từ chối gói `DiscardPolicy`/`CallerRunsPolicy`, ngăn chặn việc tạo thread tràn lan dẫn đến lỗi `OutOfMemoryError`.
  > 3. **Giải phóng tài nguyên Socket:** Áp dụng khối `try-with-resources` và luôn đóng các luồng I/O, Socket trong khối `finally cleanup()` khi Client mất kết nối đột ngột."*

---

### Câu 7: Cơ chế Token xác thực một lần giải quyết vấn đề bảo mật gì?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, nếu Client kết nối thẳng vào cổng TCP mà chỉ truyền mã PIN, mã PIN phòng họp sẽ phải gửi qua lại liên tục và Server TCP sẽ phải tự truy vấn cơ sở dữ liệu để kiểm tra mật khẩu.
  > Nhóm em thiết kế cơ chế **Token một lần (One-Time Join Token)**:
  > 1. Client xác thực phòng và mã PIN qua Web Server HTTP (`POST /api/rooms/join`).
  > 2. Nếu mật khẩu đúng, Web Server sinh ra một chuỗi UUID Token ngẫu nhiên, gắn với Room ID và có thời hạn sống chỉ 5 phút trong bộ nhớ.
  > 3. Client dùng Token này để bắt tay qua cổng TCP (`JOIN_REQUEST`). TCP Server tiêu thụ Token (ngay lập tức xóa Token khỏi bộ nhớ) và chấp nhận kết nối.
  > Cơ chế này giúp mã PIN không bao giờ bị lộ trên kênh TCP, ngăn chặn việc tái sử dụng Token (Replay Attack) và tách biệt rõ ràng giữa tầng xác thực nghiệp vụ (Web) và tầng báo hiệu thời gian thực (TCP)."*

---

### Câu 8: Thuật toán Nagle trên TCP ảnh hưởng thế nào đến tính năng Chat và tại sao phải bật `setTcpNoDelay(true)`?
* **Trả lời:**
  > *"Dạ thưa thầy/cô, theo mặc định của hệ điều hành, giao thức TCP kích hoạt thuật toán Nagle (`Nagle's Algorithm`). Thuật toán này sẽ giữ lại các gói tin nhỏ (như tin nhắn chat chỉ vài chục bytes) trong bộ đệm tạm thời khoảng vài chục đến hàng trăm mili-giây để chờ gom đủ một gói tin lớn (MSS) rồi mới gửi đi nhằm tiết kiệm header mạng.
  > Điều này làm cho tin nhắn chat hoặc tín hiệu bật/tắt mic bị trễ một khoảng thấy rõ.
  > Do đó, trong cả Server và Client, nhóm em đều thiết lập `socket.setTcpNoDelay(true)` để vô hiệu hóa thuật toán Nagle, ép buộc TCP phải gửi gói tin đi ngay lập tức khi gọi lệnh `flush()`, đảm bảo tính tức thời của phòng họp."*
