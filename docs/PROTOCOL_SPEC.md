# TÀI LIỆU ĐẶC TẢ GIAO THỨC HỆ THỐNG HỘI THẢO TRỰC TUYẾN
## (PROTOCOL SPECIFICATION - VKU REAL-TIME CONFERENCE)

---

## I. MÔ HÌNH KIẾN TRÚC PHÂN TẦNG GIAO THỨC

Hệ thống được thiết kế theo mô hình lai (Hybrid Architecture) kết hợp 3 tầng giao thức riêng biệt để giải quyết tối ưu các yêu cầu kỹ thuật đối lập nhau:

```
+-------------------------------------------------------------------------+
|                          ỨNG DỤNG HỘI THẢO                             |
+---------------------+-------------------------+-------------------------+
| (1) Web REST API    | (2) Kênh Báo hiệu & Chat | (3) Kênh Thoại Thời gian|
|     (HTTP/1.1)      |    (TCP Socket Stream)  |     thực (UDP Datagram) |
+---------------------+-------------------------+-------------------------+
|     Giao thức TCP   |       Giao thức TCP     |      Giao thức UDP      |
+---------------------+-------------------------+-------------------------+
|                         Giao thức mạng IP                               |
+-------------------------------------------------------------------------+
```

---

## II. TẦNG 1: ĐẶC TẢ WEB SERVER HTTP RESTFUL API

* **Địa chỉ mặc định:** `http://<server-ip>:8080`
* **Định dạng dữ liệu:** `application/json; charset=UTF-8`

### 1. `GET /api/rooms/list`
* **Mục đích:** Truy vấn danh sách các phòng hội thảo đang trực tuyến.
* **Mã phản hồi:** `200 OK`
* **Cấu trúc dữ liệu trả về (JSON):**
```json
[
  {
    "roomId": "VKU567",
    "roomName": "Hội thảo Khoa học VKU",
    "participantCount": 3,
    "maxParticipants": 20,
    "isFull": false,
    "createdAt": 1732123456789
  }
]
```

### 2. `POST /api/rooms/create`
* **Mục đích:** Khởi tạo một phòng hội thảo mới và cấp quyền Chủ tọa (Host).
* **Dữ liệu gửi lên (Request Body):**
```json
{
  "roomName": "Hội thảo VKU 2026",
  "roomPin": "1234",
  "maxParticipants": 20
}
```
* **Mã phản hồi:** `200 OK` hoặc `400 Bad Request`
* **Dữ liệu trả về (Response):**
```json
{
  "success": true,
  "roomId": "VKU882",
  "roomName": "Hội thảo VKU 2026",
  "token": "4f8a9c2b1e0d3f7a6b5c4d3e2f1a0b9c",
  "tcpPort": 8888,
  "udpPort": 9999
}
```

### 3. `POST /api/rooms/join`
* **Mục đích:** Xác thực người dùng và cấp Token tham gia phòng họp (Token chỉ dùng 1 lần, hạn dùng 5 phút).
* **Dữ liệu gửi lên (Request Body):**
```json
{
  "roomId": "VKU882",
  "displayName": "Phạm Văn Thắng",
  "roomPin": "1234"
}
```
* **Mã phản hồi:** 
  * `200 OK`: Xác thực thành công, cấp Token.
  * `403 Forbidden`: Sai mã PIN phòng.
  * `404 Not Found`: Không tồn tại mã phòng.
  * `400 Bad Request`: Phòng đã đầy số lượng tối đa.

### 4. `GET /api/server/stats`
* **Mục đích:** Cung cấp thông số hiệu năng máy chủ cho Dashboard quản trị.
* **Mã phản hồi:** `200 OK`
* **Dữ liệu trả về:**
```json
{
  "status": "ONLINE",
  "uptimeSeconds": 3600,
  "activeRooms": 2,
  "totalClients": 8,
  "udpPacketsRelayed": 154200,
  "udpPacketRatePerSec": 150.4,
  "memoryUsedMb": 38,
  "memoryTotalMb": 256,
  "httpPort": 8080,
  "tcpPort": 8888,
  "udpPort": 9999
}
```

### 5. `POST /api/files/upload?roomId=...&fileName=...&uploader=...`
* **Mục đích:** Tải lên tệp tài liệu thuyết trình để chia sẻ vào phòng họp.
* **Body:** Luồng nhị phân raw bytes của tệp tin.

### 6. `GET /api/files/download?fileId=...`
* **Mục đích:** Tải tệp tin về máy tính thành viên với header `Content-Disposition: attachment`.

---

## III. TẦNG 2: ĐẶC TẢ KÊNH BÁO HIỆU & ĐIỀU KHIỂN TCP (CONTROL CHANNEL)

* **Cổng mặc định:** `8888`
* **Cơ chế đóng gói (Framing):** **Newline-Delimited JSON (NDJSON)**. Mỗi bản tin là một chuỗi JSON chuẩn nằm trọn vẹn trên **1 dòng văn bản duy nhất**, kết thúc bằng ký tự ngắt dòng `\n`. Điều này loại bỏ hoàn toàn vấn đề dính gói (Packet Merging) và phân mảnh gói của luồng TCP stream.

### 1. Cấu trúc bản tin chung (`ProtocolMessage`)
```json
{
  "type": "CHAT_MESSAGE",
  "roomId": "VKU882",
  "senderId": "user1234",
  "payload": "...",
  "timestamp": 1732123456789
}
```

### 2. Các loại bản tin (`MessageType`)

| MessageType | Chiều gửi | Mục đích & Dữ liệu trong `payload` |
| :--- | :---: | :--- |
| `JOIN_REQUEST` | Client $\rightarrow$ Server | Gửi token, roomId, displayName, udpPort, countryCode. |
| `JOIN_SUCCESS` | Server $\rightarrow$ Client | Chấp nhận kết nối, trả về userId, danh sách thành viên hiện có. |
| `JOIN_REJECTED` | Server $\rightarrow$ Client | Từ chối kết nối (kèm chuỗi lý do từ chối). |
| `USER_JOINED` | Server $\rightarrow$ Room | Broadcast thông báo có thành viên mới gia nhập phòng. |
| `USER_LEFT` | Server $\rightarrow$ Room | Broadcast thông báo thành viên vừa rời phòng hoặc ngắt kết nối. |
| `CHAT_MESSAGE` | Hai chiều | Tin nhắn văn bản phòng họp (`ChatMessage` JSON). |
| `STATE_CHANGE` | Hai chiều | Cập nhật trạng thái ngoại vi (`isMicMuted`, `isCamMuted`). |
| `FILE_SHARED` | Server $\rightarrow$ Room | Thông báo có tệp tin mới được chia sẻ kèm URL tải về. |
| `SCREEN_FRAME` | Hai chiều | Khung ảnh JPEG (chuỗi Base64) chia sẻ màn hình máy tính. |
| `PING` / `PONG` | Hai chiều | Đo độ trễ RTT (Client gửi timestamp, Server gửi lại đúng timestamp đó). |
| `HOST_COMMAND` | Host $\rightarrow$ Server | Lệnh quản trị: `{"action": "MUTE_ALL"}` hoặc `{"action": "KICK", "targetUserId": "..."}`. |
| `KICKED` | Server $\rightarrow$ Client | Thông báo cho Client biết đã bị Chủ tọa mời ra khỏi phòng. |

---

## IV. TẦNG 3: ĐẶC TẢ KÊNH ÂM THANH THOẠI UDP (MEDIA STREAMING)

* **Cổng mặc định:** `9999`
* **Định dạng âm thanh gốc:** PCM Linear, Sample Rate 16.000 Hz, 16-bit Little-Endian, Mono (1 kênh).
* **Đặc tính kỹ thuật:** Không bắt tay, không báo nhận ACK, kích thước header siêu nhẹ, ưu tiên tốc độ tối đa và độ trễ thấp nhất.

### 1. Khuôn dạng gói tin nhị phân (`AudioPacket`)
Toàn bộ gói tin được đóng gói nhị phân chặt chẽ theo cấu trúc byte sau:

```
+-------------+----------------+----------------+------------------+------------------+
| Magic (1B)  | RoomLen (1B)   | RoomId (var)   | SenderLen (1B)   | SenderId (var)   |
+-------------+----------------+----------------+------------------+------------------+
| SeqNum (8B) | Timestamp (8B) | DataLen (2B)   | Dữ liệu PCM Audio (DataLen bytes)   |
+-------------+----------------+----------------+-------------------------------------+
```

| Trường dữ liệu | Kiểu | Kích thước | Mô tả kỹ thuật |
| :--- | :---: | :---: | :--- |
| **Magic Byte** | `byte` | 1 byte | Giá trị cố định `0x56` (Ký tự 'V' - VKU) để nhận diện gói tin hợp lệ. |
| **RoomId Length** | `byte` | 1 byte | Độ dài chuỗi mã phòng (vd: 6 bytes cho "VKU882"). |
| **RoomId** | `byte[]` | var (6B) | Chuỗi mã phòng dạng UTF-8. |
| **SenderId Length**| `byte` | 1 byte | Độ dài định danh người gửi (vd: 8 bytes). |
| **SenderId** | `byte[]` | var (8B) | Mã định danh duy nhất của người phát biểu. |
| **Sequence Number**| `long` | 8 bytes | Số thứ tự tăng dần của gói tin, dùng cho Jitter Buffer sắp xếp lại. |
| **Timestamp** | `long` | 8 bytes | Thời điểm thu âm phía máy gửi (epoch milliseconds). |
| **Payload Length** | `short` | 2 bytes | Kích thước khối âm thanh PCM (thường là 640 bytes). |
| **Audio Payload** | `byte[]` | 640 bytes | Dữ liệu sóng âm thanh PCM 16-bit thô (20ms âm thanh). |

### 2. Tính toán băng thông & Khả năng chống phân mảnh IP (MTU)
* **Kích thước một khung âm thanh 20ms:**
  $$\text{Frame Size} = 16.000 \text{ samples/s} \times 2 \text{ bytes/sample} \times 0.02 \text{ s} = 640 \text{ bytes}$$
* **Tổng kích thước gói tin qua UDP:**
  $$\text{Packet Size} \approx 52 \text{ bytes (Header)} + 640 \text{ bytes (Data)} = 692 \text{ bytes}$$
* **Đánh giá MTU:** Kích thước **692 bytes** nhỏ hơn rất nhiều so với chuẩn Ethernet MTU **1500 bytes**. Do đó, gói tin **hoàn toàn không bị phân mảnh IP (No IP Fragmentation)**, giúp giảm tỷ lệ rơi gói và tối ưu hóa bộ nhớ đệm card mạng.
* **Tốc độ gói tin:** Mỗi người nói tạo ra đúng **50 gói tin/giây** ($1000\text{ms} / 20\text{ms} = 50$).
* **Băng thông:** $692 \text{ bytes} \times 8 \times 50 \approx 276.8 \text{ kbps}$ (cực kỳ nhẹ đối với mạng LAN 100Mbps/1Gbps).

### 3. Cơ chế Bộ đệm chống rung giật (Jitter Buffer Algorithm)
* **Nguyên lý:** Mạng UDP có thể làm các gói tin đến không đều (Jitter) hoặc bị đảo lộn thứ tự (Out-of-order).
* Phía Client nhận nạp gói tin vào hàng đợi ưu tiên `PriorityQueue<AudioPacket>` sắp xếp tăng dần theo `SequenceNumber`.
* Duy trì độ trễ đệm mục tiêu $\Delta t = 50\text{ms}$ (~2 đến 3 gói tin).
* Nếu gói tin đến quá muộn so với gói vừa phát: Tự động loại bỏ (Drop) để tránh hiện tượng nói lặp tiếng.
* Giới hạn tối đa 30 gói để chống hiện tượng tích lũy trễ (Buffer Bloat).
