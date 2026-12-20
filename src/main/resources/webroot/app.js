// Script điều khiển Bảng điều khiển Máy chủ Hội thảo VKU (Realtime QoS + Lịch sử + Phát ghi âm WAV)

const MAX_POINTS = 45;
const udpRateSeries = new Array(MAX_POINTS).fill(0);
const udpKBSeries = new Array(MAX_POINTS).fill(0);
const tcpKBSeries = new Array(MAX_POINTS).fill(0);
const ramMbSeries = new Array(MAX_POINTS).fill(0);

function formatUptime(seconds) {
    const h = Math.floor(seconds / 3600);
    const m = Math.floor((seconds % 3600) / 60);
    const s = Math.floor(seconds % 60);
    const pad = (n) => String(n).padStart(2, '0');
    return `${pad(h)}:${pad(m)}:${pad(s)}`;
}

function formatDuration(seconds) {
    if (!seconds || seconds < 0) return '0 giây';
    const m = Math.floor(seconds / 60);
    const s = Math.floor(seconds % 60);
    if (m === 0) return `${s} giây`;
    return `${m} phút ${s} giây`;
}

function formatDate(timestamp) {
    if (!timestamp) return '-';
    const d = new Date(timestamp);
    return d.toLocaleTimeString('vi-VN') + ' ' + d.toLocaleDateString('vi-VN');
}

function formatSize(bytes) {
    if (!bytes) return '0 B';
    if (bytes < 1024) return bytes + ' B';
    if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
    return (bytes / (1024 * 1024)).toFixed(2) + ' MB';
}

function escapeHtml(str) {
    if (!str) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#039;');
}

function drawDualChart(canvasId, series1, color1, label1, series2, color2, label2, minMax) {
    const canvas = document.getElementById(canvasId);
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const w = canvas.width;
    const h = canvas.height;

    ctx.clearRect(0, 0, w, h);

    const padTop = 22;
    const padBottom = 16;
    const padLeft = 8;
    const padRight = 8;
    const plotW = w - padLeft - padRight;
    const plotH = h - padTop - padBottom;

    // Tính scale chung
    let maxVal = minMax;
    for (let i = 0; i < series1.length; i++) {
        if (series1[i] > maxVal) maxVal = series1[i] * 1.2;
        if (series2[i] > maxVal) maxVal = series2[i] * 1.2;
    }

    // Lưới ngang
    ctx.strokeStyle = 'rgba(148, 163, 184, 0.16)';
    ctx.lineWidth = 1;
    for (let i = 0; i <= 3; i++) {
        const y = padTop + (plotH * i) / 3;
        ctx.beginPath();
        ctx.moveTo(padLeft, y);
        ctx.lineTo(padLeft + plotW, y);
        ctx.stroke();
    }

    // Vẽ chú giải nhỏ góc trên
    ctx.font = '11px Inter, sans-serif';
    ctx.fillStyle = color1;
    ctx.fillText(`● ${label1}`, padLeft + 2, 13);
    ctx.fillStyle = color2;
    ctx.fillText(`● ${label2}`, padLeft + 150, 13);
    ctx.fillStyle = '#94a3b8';
    ctx.fillText(`Max: ${maxVal.toFixed(0)}`, w - 70, 13);

    function plotLine(data, color, fillAlpha) {
        ctx.beginPath();
        for (let i = 0; i < data.length; i++) {
            const x = padLeft + (plotW * i) / (data.length - 1);
            const y = padTop + plotH - (Math.min(1, data[i] / maxVal) * plotH);
            if (i === 0) ctx.moveTo(x, y);
            else ctx.lineTo(x, y);
        }
        ctx.strokeStyle = color;
        ctx.lineWidth = 2.2;
        ctx.stroke();

        // Fill nhẹ
        ctx.lineTo(padLeft + plotW, padTop + plotH);
        ctx.lineTo(padLeft, padTop + plotH);
        ctx.closePath();
        ctx.fillStyle = fillAlpha;
        ctx.fill();
    }

    plotLine(series2, color2, 'rgba(99, 102, 241, 0.12)');
    plotLine(series1, color1, 'rgba(56, 189, 248, 0.16)');
}

async function fetchStats() {
    try {
        const res = await fetch('/api/server/stats');
        if (!res.ok) throw new Error('HTTP ' + res.status);
        const data = await res.json();

        const statusEl = document.getElementById('server-status');
        statusEl.className = 'status-pill status-online';
        statusEl.innerHTML = '<span class="pulse-dot"></span> ĐANG HOẠT ĐỘNG';

        document.getElementById('stat-uptime').innerText = formatUptime(data.uptimeSeconds || 0);
        document.getElementById('stat-rooms').innerText = data.activeRooms || 0;
        document.getElementById('stat-clients').innerText = data.totalClients || 0;

        const udpRate = data.udpPacketRatePerSec || 0;
        const udpKB = data.udpBandwidthKBps || 0;
        const tcpKB = data.tcpBandwidthKBps || 0;
        const usedRam = data.memoryUsedMb || 0;

        document.getElementById('stat-udp-rate').innerText = udpRate.toFixed(1) + ' pkt/s';
        document.getElementById('stat-memory').innerText = `${usedRam} / ${data.memoryTotalMb || 0} MB`;
        document.getElementById('qos-udp-badge').innerText = `${udpRate.toFixed(1)} pkt/s • ${udpKB.toFixed(1)} KB/s`;
        document.getElementById('qos-tcp-badge').innerText = `TCP: ${tcpKB.toFixed(1)} KB/s • RAM: ${usedRam} MB`;

        if (data.httpPort) document.getElementById('port-http').innerText = data.httpPort;
        if (data.tcpPort) document.getElementById('port-tcp').innerText = data.tcpPort;
        if (data.udpPort) document.getElementById('port-udp').innerText = data.udpPort;
        if (data.discoveryPort) document.getElementById('port-disc').innerText = data.discoveryPort;

        // Cập nhật chuỗi dữ liệu biểu đồ
        udpRateSeries.push(udpRate);
        if (udpRateSeries.length > MAX_POINTS) udpRateSeries.shift();
        udpKBSeries.push(udpKB);
        if (udpKBSeries.length > MAX_POINTS) udpKBSeries.shift();
        tcpKBSeries.push(tcpKB);
        if (tcpKBSeries.length > MAX_POINTS) tcpKBSeries.shift();
        ramMbSeries.push(usedRam);
        if (ramMbSeries.length > MAX_POINTS) ramMbSeries.shift();

        drawDualChart('chart-udp', udpRateSeries, '#38bdf8', 'UDP (pkt/s)', udpKBSeries, '#a855f7', 'UDP (KB/s)', 50);
        drawDualChart('chart-tcp-ram', tcpKBSeries, '#22c55e', 'TCP (KB/s)', ramMbSeries, '#f59e0b', 'RAM (MB)', 100);
    } catch (err) {
        const statusEl = document.getElementById('server-status');
        statusEl.className = 'status-pill status-offline';
        statusEl.innerHTML = '<span class="pulse-dot"></span> MẤT KẾT NỐI';
    }
}

async function fetchRooms() {
    try {
        const res = await fetch('/api/rooms/list');
        if (!res.ok) return;
        const rooms = await res.json();

        document.getElementById('rooms-count-badge').innerText = `${rooms.length} phòng`;
        const tbody = document.getElementById('rooms-table-body');

        if (rooms.length === 0) {
            tbody.innerHTML = `<tr><td colspan="5" class="text-center text-muted">Chưa có phòng hội thảo nào được tạo</td></tr>`;
            return;
        }

        let html = '';
        for (const r of rooms) {
            const isFull = r.isFull || (r.participantCount >= r.maxParticipants);
            let tags = isFull
                ? '<span class="tag-full">Đầy phòng</span>'
                : '<span class="tag-active">Đang mở</span>';
            if (r.waitingRoomEnabled) {
                tags += ' <span class="tag-wait">⏳ Phòng chờ</span>';
            }
            if (r.isRecording) {
                tags += ' <span class="tag-rec">● REC</span>';
            }

            html += `
                <tr>
                    <td><strong>${escapeHtml(r.roomId)}</strong></td>
                    <td>${escapeHtml(r.roomName)}</td>
                    <td>${r.participantCount} / ${r.maxParticipants}</td>
                    <td>${tags}</td>
                    <td>${formatDate(r.createdAt)}</td>
                </tr>
            `;
        }
        tbody.innerHTML = html;
    } catch (err) {
        console.warn('Lỗi lấy danh sách phòng:', err);
    }
}

let lastHistorySignature = '';

async function fetchHistory(forceRender = false) {
    try {
        const res = await fetch('/api/history/list');
        if (!res.ok) return;
        const items = await res.json();

        // Tránh re-render DOM khi dữ liệu không đổi để không làm ngắt <audio> đang phát!
        const sig = JSON.stringify(items.map(i => [i.meetingId, i.active, i.participantCount, i.chatCount, i.fileCount, i.pollCount, (i.recordings || []).length]));
        if (!forceRender && sig === lastHistorySignature) {
            return;
        }
        lastHistorySignature = sig;

        document.getElementById('history-count-badge').innerText = `${items.length} phiên họp`;
        const tbody = document.getElementById('history-table-body');
        if (items.length === 0) {
            tbody.innerHTML = `<tr><td colspan="6" class="text-center text-muted">Chưa có lịch sử cuộc họp nào được lưu</td></tr>`;
            return;
        }

        let html = '';
        for (const m of items) {
            const stateBadge = m.active
                ? '<span class="tag-active">Đang diễn ra</span>'
                : '<span class="tag-ended">Đã kết thúc</span>';

            let recHtml = '<span class="text-muted">Chưa ghi âm</span>';
            if (m.recordings && m.recordings.length > 0) {
                recHtml = m.recordings.map(r => {
                    const url = `/api/recordings/download?file=${encodeURIComponent(r.fileName)}`;
                    return `
                        <div class="rec-player-box">
                            <audio controls preload="none" src="${url}"></audio>
                            <a class="download-link" href="${url}&download=1">⬇ ${escapeHtml(r.fileName)} (${r.durationSeconds}s)</a>
                        </div>
                    `;
                }).join('');
            }

            html += `
                <tr>
                    <td><strong>${escapeHtml(m.roomId)}</strong><br>${stateBadge}</td>
                    <td><strong>${escapeHtml(m.roomName)}</strong><br><span class="text-muted">Chủ tọa: ${escapeHtml(m.hostName)}</span></td>
                    <td>${formatDate(m.startTime)}<br><span class="text-muted">Thời lượng: ${formatDuration(m.durationSeconds)}</span></td>
                    <td>👥 ${m.participantCount} lượt • 💬 ${m.chatCount} tin<br>📎 ${m.fileCount} tệp • 📊 ${m.pollCount} poll</td>
                    <td>${recHtml}</td>
                    <td><button class="btn btn-secondary btn-sm" onclick="openHistoryDetail('${escapeHtml(m.meetingId)}')">📋 Xem biên bản</button></td>
                </tr>
            `;
        }
        tbody.innerHTML = html;
    } catch (err) {
        console.warn('Lỗi lấy lịch sử cuộc họp:', err);
    }
}

async function openHistoryDetail(meetingId) {
    try {
        const res = await fetch('/api/history/detail?meetingId=' + encodeURIComponent(meetingId));
        if (!res.ok) return;
        const m = await res.json();

        document.getElementById('modal-title').innerText = `📋 Biên bản cuộc họp: ${m.roomName} (${m.roomId})`;
        let html = '';

        // 1. Thành viên
        html += `<div class="modal-section"><h3>👥 Danh sách thành viên tham gia (${(m.participants || []).length})</h3>`;
        if (!m.participants || m.participants.length === 0) {
            html += `<p class="text-muted">Chưa có thành viên nào.</p>`;
        } else {
            html += `<ul class="detail-list">` + m.participants.map(p =>
                `<li><b>${escapeHtml(p.displayName)}</b> (${escapeHtml(p.countryCode || 'VN')}) ${p.isHost ? '<span class="tag-active">Chủ tọa</span>' : ''} — Vào: ${formatDate(p.joinedAt)}${p.leftAt ? ' | Rời: ' + formatDate(p.leftAt) : ' | Đang online'}</li>`
            ).join('') + `</ul>`;
        }
        html += `</div>`;

        // 2. Tài liệu chia sẻ + SHA-256
        html += `<div class="modal-section"><h3>📎 Tài liệu đã chia sẻ &amp; Mã băm SHA-256 (${(m.sharedFiles || []).length})</h3>`;
        if (!m.sharedFiles || m.sharedFiles.length === 0) {
            html += `<p class="text-muted">Không có tệp tin nào được chia sẻ.</p>`;
        } else {
            html += `<ul class="detail-list">` + m.sharedFiles.map(f =>
                `<li><a class="download-link" href="/api/files/download?fileId=${encodeURIComponent(f.fileId)}">⬇ <b>${escapeHtml(f.fileName)}</b></a> (${formatSize(f.fileSize)}) — bởi ${escapeHtml(f.uploader)}<br><code class="sha-code">SHA-256: ${escapeHtml(f.sha256 || 'N/A')}</code></li>`
            ).join('') + `</ul>`;
        }
        html += `</div>`;

        // 3. Bình chọn Live Poll
        html += `<div class="modal-section"><h3>📊 Kết quả Bình chọn trực tiếp (${(m.polls || []).length})</h3>`;
        if (!m.polls || m.polls.length === 0) {
            html += `<p class="text-muted">Không có cuộc bình chọn nào.</p>`;
        } else {
            for (const p of m.polls) {
                const votesMap = p.votes || {};
                const voteValues = Object.values(votesMap);
                const total = voteValues.length;
                html += `<div class="poll-summary-box"><strong>${escapeHtml(p.question)}</strong> <span class="text-muted">(${total} phiếu)</span>`;
                (p.options || []).forEach((opt, idx) => {
                    const cnt = voteValues.filter(v => v === idx).length;
                    const pct = total > 0 ? Math.round((cnt * 100) / total) : 0;
                    html += `<div class="poll-bar-row"><span>${escapeHtml(opt)}: <b>${pct}%</b> (${cnt})</span><div class="poll-track"><div class="poll-fill" style="width:${pct}%"></div></div></div>`;
                });
                html += `</div>`;
            }
        }
        html += `</div>`;

        // 4. Lịch sử Chat
        html += `<div class="modal-section"><h3>💬 Nhật ký trò chuyện (${(m.chatMessages || []).length})</h3>`;
        if (!m.chatMessages || m.chatMessages.length === 0) {
            html += `<p class="text-muted">Không có tin nhắn nào.</p>`;
        } else {
            html += `<div class="chat-log-box">` + m.chatMessages.map(c =>
                `<div><span class="text-muted">[${formatDate(c.timestamp)}]</span> <b>${escapeHtml(c.senderName)}:</b> ${escapeHtml(c.content)}</div>`
            ).join('') + `</div>`;
        }
        html += `</div>`;

        document.getElementById('modal-body').innerHTML = html;
        document.getElementById('history-modal').classList.remove('hidden');
    } catch (err) {
        alert('Không thể tải chi tiết biên bản: ' + err.message);
    }
}

function closeHistoryModal() {
    document.getElementById('history-modal').classList.add('hidden');
}

async function handleCreateRoom(e) {
    e.preventDefault();
    const nameInput = document.getElementById('input-room-name');
    const pinInput = document.getElementById('input-room-pin');
    const waitInput = document.getElementById('input-waiting-room');
    const resultBox = document.getElementById('create-result');

    const roomName = nameInput.value.trim();
    const roomPin = pinInput.value.trim();
    const waitingRoomEnabled = waitInput ? waitInput.checked : false;

    if (!roomName) return;

    try {
        const res = await fetch('/api/rooms/create', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ roomName, roomPin, maxParticipants: 20, waitingRoomEnabled, hostName: 'Web Admin' })
        });
        const data = await res.json();

        resultBox.classList.remove('hidden');
        if (data.success) {
            resultBox.className = 'alert-box alert-success';
            resultBox.innerHTML = `<strong>Tạo phòng thành công!</strong><br>Mã phòng: <b>${escapeHtml(data.roomId)}</b><br>Tên phòng: ${escapeHtml(data.roomName)}`;
            nameInput.value = '';
            pinInput.value = '';
            if (waitInput) waitInput.checked = false;
            fetchData(true);
        } else {
            resultBox.className = 'alert-box alert-error';
            resultBox.innerText = data.error || 'Lỗi không xác định khi tạo phòng';
        }
    } catch (err) {
        resultBox.classList.remove('hidden');
        resultBox.className = 'alert-box alert-error';
        resultBox.innerText = 'Lỗi kết nối tới máy chủ: ' + err.message;
    }
}

async function fetchUsers() {
    try {
        const res = await fetch('/api/users/list');
        if (!res.ok) return;
        const data = await res.json();

        const dbEl = document.getElementById('sqlite-db-path');
        if (dbEl && data.dbPath) dbEl.innerText = 'CSDL: ' + data.dbPath;

        const badge = document.getElementById('users-count-badge');
        const users = data.users || [];
        if (badge) badge.innerText = `${users.length} tài khoản`;

        const tbody = document.getElementById('users-table-body');
        if (!tbody) return;

        if (users.length === 0) {
            tbody.innerHTML = `<tr><td colspan="9" class="text-center text-muted">Chưa có tài khoản nào được đăng ký</td></tr>`;
            return;
        }

        tbody.innerHTML = users.map(u => {
            const roleTag = (u.role === 'ADMIN')
                ? `<span class="tag-active">ADMIN</span>`
                : `<span class="badge">USER</span>`;
            const lastLogin = u.lastLoginAt ? formatDate(u.lastLoginAt) : '<span class="text-muted">Chưa đăng nhập</span>';
            const delBtn = (u.username && u.username.toLowerCase() === 'admin')
                ? '<span class="text-muted">Mặc định</span>'
                : `<button class="btn btn-secondary btn-sm" onclick="deleteUserAccount(${u.id}, '${escapeHtml(u.username)}')">🗑 Xóa</button>`;
            return `
                <tr>
                    <td>#${u.id}</td>
                    <td><strong>${escapeHtml(u.username)}</strong></td>
                    <td>${escapeHtml(u.displayName)}</td>
                    <td>${escapeHtml(u.email || '-')}</td>
                    <td>${roleTag}</td>
                    <td>${formatDate(u.createdAt)}</td>
                    <td>${lastLogin}</td>
                    <td>${u.loginCount || 0}</td>
                    <td>${delBtn}</td>
                </tr>
            `;
        }).join('');
    } catch (err) {
        console.warn('Lỗi tải danh sách tài khoản SQLite:', err);
    }
}

async function deleteUserAccount(id, username) {
    if (!confirm(`Bạn có chắc muốn xóa tài khoản '${username}' khỏi SQLite?`)) return;
    try {
        const res = await fetch('/api/users/delete', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ id })
        });
        const data = await res.json();
        if (data.success) {
            fetchUsers();
        } else {
            alert(data.message || 'Không thể xóa tài khoản');
        }
    } catch (err) {
        alert('Lỗi kết nối: ' + err.message);
    }
}

function fetchData(forceHistory = false) {
    fetchStats();
    fetchRooms();
    fetchUsers();
    fetchHistory(forceHistory);
}

fetchData(true);
setInterval(() => fetchData(false), 1500);
