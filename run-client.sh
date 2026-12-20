#!/bin/bash
echo "========================================================"
echo "  KHỞI ĐỘNG ỨNG DỤNG HỘI THẢO TRỰC TUYẾN VKU (CLIENT)"
echo "========================================================"
echo ""

if [ ! -f "target/vku-online-conference-1.0.0.jar" ]; then
    echo "[THÔNG BÁO] Đang biên dịch dự án với Maven..."
    mvn clean package -DskipTests
    if [ $? -ne 0 ]; then
        echo "[LỖI] Biên dịch Maven thất bại!"
        exit 1
    fi
fi

echo "[OK] Đang khởi chạy Giao diện Sảnh chờ Client..."
java -cp target/vku-online-conference-1.0.0.jar vn.vku.dacs4.client.ClientMain "$@"
