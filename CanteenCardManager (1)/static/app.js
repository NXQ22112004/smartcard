// Giao dien quan ly the can tin: goi API Flask, hien trang thai, nhat ky thao tac va nhat ky APDU.
const $ = (id) => document.getElementById(id);
let toastTimer;
let photoDataUrl = null;   // anh nguoi dung chon, gui len backend de nen

const STATE_CLASS = { 0: "st-blank", 1: "st-active", 2: "st-blocked", 3: "st-dead" };

function notify(message) {
  const t = $("toast");
  t.textContent = message;
  t.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.remove("show"), 3600);
}

function log(message, ok = true) {
  const box = $("log");
  const empty = box.querySelector(".log-empty");
  if (empty) empty.remove();
  const row = document.createElement("div");
  row.className = "log-item " + (ok ? "ok" : "err");
  const time = document.createElement("span");
  time.className = "time";
  time.textContent = new Date().toLocaleTimeString("vi-VN");
  const msg = document.createElement("span");
  msg.className = "message";
  msg.textContent = message;
  row.append(time, msg);
  box.prepend(row);
}

async function api(url, body) {
  const opt = body === undefined ? {} : {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  };
  const r = await fetch(url, opt);
  const data = await r.json();
  if (!r.ok || data.error) throw new Error(data.error || "Có lỗi xảy ra");
  return data;
}

// Chay mot thao tac: ghi nhat ky, bao toast, lam moi trang thai va nhat ky APDU
async function action(label, fn) {
  try {
    const d = await fn();
    log(d.message || label, true);
    notify(d.message || "Thành công");
    return d;
  } catch (e) {
    log(label + ": " + e.message, false);
    notify(e.message);
    throw e;
  } finally {
    await refreshStatus();
    await loadApduLog();
  }
}

async function loadReaders() {
  try {
    const d = await api("/api/readers");
    const s = $("readerSelect");
    s.innerHTML = "";
    if (!d.readers.length) {
      s.add(new Option("Không tìm thấy đầu đọc PC/SC", ""));
      return;
    }
    d.readers.forEach((r) => s.add(new Option(r, r)));
  } catch (e) {
    $("readerSelect").innerHTML = '<option value="">Không đọc được danh sách đầu đọc</option>';
    notify(e.message);
  }
}

async function refreshStatus() {
  let s;
  try {
    s = await api("/api/status");
  } catch (e) {
    s = { connected: false };
    log("Đọc trạng thái: " + e.message, false);
  }
  const on = !!s.connected && s.state !== undefined;
  $("dot").classList.toggle("on", on);
  $("connectionText").textContent = on ? "Đã kết nối" : "Chưa kết nối";
  $("sReader").textContent = s.reader || "Chưa kết nối";
  $("sCardId").textContent = on ? (s.state === 0 ? "Chưa cấp" : s.cardId) : "—";
  const st = $("sState");
  st.className = on ? "badge " + STATE_CLASS[s.state] : "";
  st.textContent = on ? s.stateText : "—";
  $("sTries").textContent = on ? s.tries : "—";
  $("sPin").textContent = on ? (s.pinValidated ? "Đã xác thực" : "Chưa xác thực") : "—";
  $("sPhoto").textContent = on ? (s.photoLen ? s.photoLen + " byte" : "Chưa có") : "—";
  // Chi the trang moi phat hanh duoc
  $("issueBtn").disabled = on && s.state !== 0;
  $("issueTag").textContent = !on ? "Hồ sơ 112 byte + ảnh" : s.state === 0 ? "Thẻ trắng: sẵn sàng phát hành" : "Thẻ đã phát hành";
}

async function loadApduLog() {
  try {
    const d = await api("/api/apdu-log");
    const pre = $("apduLog");
    pre.textContent = d.log.length ? d.log.map((e) => `${e.time} ${e.dir} ${shortHex(e.hex)}`).join("\n") : "Chưa có lệnh nào.";
    pre.scrollTop = pre.scrollHeight;
  } catch (_) { /* khong chan giao dien neu loi nhat ky */ }
}

// Dong dai (khoi anh 240 byte) chi hien 24 byte dau va tong so byte cho de doc
function shortHex(hex) {
  const parts = hex.split(" ");
  return parts.length <= 40 ? hex : `${parts.slice(0, 24).join(" ")} … (${parts.length} byte)`;
}

// Dem byte UTF-8 (the luu theo byte, chu co dau chiem 2-3 byte)
function byteCounter(input, max) {
  const out = document.createElement("small");
  out.className = "counter";
  input.after(out);
  const update = () => {
    const n = new TextEncoder().encode(input.value).length;
    out.textContent = `${n}/${max} byte`;
    out.classList.toggle("over", n > max);
    input.setCustomValidity(n > max ? `Vượt quá ${max} byte` : "");
  };
  input.addEventListener("input", update);
  update();
}

function fmtDate(iso) {
  if (!iso) return "—";
  const [y, m, d] = iso.split("-");
  return `${d}/${m}/${y}`;
}

function showPhoto(box, url, emptyText) {
  box.innerHTML = "";
  if (url) {
    const img = document.createElement("img");
    img.src = url;
    img.alt = "Ảnh chân dung";
    box.append(img);
  } else {
    const span = document.createElement("span");
    span.textContent = emptyText;
    box.append(span);
  }
}

// ---------------- Su kien ----------------

$("refreshReaders").onclick = loadReaders;
$("connectBtn").onclick = () => action("Kết nối", () => api("/api/connect", { reader: $("readerSelect").value })).catch(() => {});
$("disconnectBtn").onclick = () => action("Ngắt kết nối", () => api("/api/disconnect", {})).catch(() => {});
$("statusBtn").onclick = refreshStatus;
$("apduRefresh").onclick = loadApduLog;
$("clearLog").onclick = () => { $("log").innerHTML = '<div class="log-empty">Chưa có thao tác nào.</div>'; };

$("photoFile").onchange = (e) => {
  const file = e.target.files[0];
  photoDataUrl = null;
  if (!file) { showPhoto($("photoPreview"), null, "Chưa chọn ảnh"); return; }
  if (file.size > 10 * 1024 * 1024) {
    notify("Ảnh lớn hơn 10 MB, hãy chọn ảnh khác.");
    e.target.value = "";
    showPhoto($("photoPreview"), null, "Chưa chọn ảnh");
    return;
  }
  const reader = new FileReader();
  reader.onload = () => { photoDataUrl = reader.result; showPhoto($("photoPreview"), photoDataUrl); };
  reader.readAsDataURL(file);
};

$("issueForm").onsubmit = async (e) => {
  e.preventDefault();
  const f = Object.fromEntries(new FormData(e.target).entries());
  if (f.pin !== f.pin2) { notify("Hai lần nhập PIN không giống nhau."); return; }
  const profile = {
    studentId: f.studentId, fullName: f.fullName, dob: f.dob, classCode: f.classCode,
    faculty: f.faculty, phone: f.phone, cardType: f.cardType, expiry: f.expiry,
  };
  try {
    const d = await action("Phát hành thẻ", () => api("/api/issue", { pin: f.pin, profile, photo: photoDataUrl }));
    $("pukValue").textContent = d.puk.slice(0, 4) + " " + d.puk.slice(4);
    $("pukBox").hidden = false;
    log(`Mã thẻ ${d.cardId}; ảnh đã nén ${d.photoBytes} byte`, true);
    e.target.pin.value = "";
    e.target.pin2.value = "";
  } catch (_) {}
};

// PUK chi hien mot lan: an va xoa khoi trang
$("pukDone").onclick = () => {
  $("pukValue").textContent = "";
  $("pukBox").hidden = true;
};

$("readBtn").onclick = async () => {
  try {
    const d = await action("Đọc hồ sơ", () => api("/api/read-profile", {}));
    const p = d.profile;
    const values = {
      studentId: p.studentId, fullName: p.fullName, dob: fmtDate(p.dob),
      classFaculty: `${p.classCode} · ${p.faculty}`, phone: p.phone,
      cardType: p.cardType === "CB" ? "Cán bộ" : "Sinh viên", expiry: fmtDate(p.expiry),
    };
    document.querySelectorAll("#profileList b[data-k]").forEach((b) => { b.textContent = values[b.dataset.k] || "—"; });
    showPhoto($("cardPhoto"), d.photo, "Thẻ chưa có ảnh");
  } catch (_) {}
};

$("pinForm").onsubmit = async (e) => {
  e.preventDefault();
  const pin = new FormData(e.target).get("pin");
  try { await action("Xác thực PIN", () => api("/api/verify-pin", { pin })); } catch (_) {}
  e.target.reset();
};

$("changePinForm").onsubmit = async (e) => {
  e.preventDefault();
  const d = Object.fromEntries(new FormData(e.target).entries());
  try { await action("Đổi PIN", () => api("/api/change-pin", d)); e.target.reset(); } catch (_) {}
};

$("unblockForm").onsubmit = async (e) => {
  e.preventDefault();
  const f = Object.fromEntries(new FormData(e.target).entries());
  if (f.newPin !== f.newPin2) { notify("Hai lần nhập PIN mới không giống nhau."); return; }
  try { await action("Mở khóa bằng PUK", () => api("/api/unblock", { puk: f.puk, newPin: f.newPin })); } catch (_) {}
  e.target.reset();
};

// ---------------- Khoi dong ----------------
document.querySelectorAll("#issueForm input[data-max]").forEach((i) => byteCounter(i, Number(i.dataset.max)));
$("issueForm").expiry.value = `${new Date().getFullYear() + 4}-06-30`;
loadReaders();
refreshStatus();
loadApduLog();
