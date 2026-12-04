"""Canteen Card Manager - backend cho applet ban dot 1 (hop dong APDU muc 9.1 cua dac ta)."""
import base64
import collections
import datetime
import io
import secrets
import threading

from flask import Flask, render_template, request, jsonify
from smartcard.System import readers
from smartcard.Exceptions import CardConnectionException

app = Flask(__name__)
lock = threading.RLock()
connection = None
connected_reader = None
apdu_log = collections.deque(maxlen=300)   # nhat ky APDU hien tren giao dien

AID = bytes.fromhex("11 22 33 44 55 00 00")
STATES = {0: "Chưa phát hành", 1: "Hoạt động", 2: "Khóa PIN", 3: "Vô hiệu"}
BLOCK = 240
PHOTO_MAX = 8192
EPOCH = datetime.date(2000, 1, 1)

# Bo cuc ho so 112 B (muc 9.1 dac ta): (ten, vi tri, do dai, kieu)
LAYOUT = [
    ("studentId", 0, 10, "ascii"),
    ("fullName", 10, 48, "utf8"),
    ("dob", 58, 4, "date4"),        # nam 2 B, thang 1 B, ngay 1 B
    ("classCode", 62, 12, "utf8"),
    ("faculty", 74, 16, "utf8"),
    ("phone", 90, 10, "ascii"),
    ("cardType", 100, 1, "type"),   # 1 = SV, 2 = CB
    ("expiry", 101, 2, "days"),     # so ngay tu 01/01/2000
]
PROFILE_LEN = 112
LABELS = {"studentId": "Mã SV", "fullName": "Họ tên", "dob": "Ngày sinh", "classCode": "Lớp",
          "faculty": "Khoa", "phone": "Số điện thoại", "cardType": "Loại thẻ", "expiry": "Hạn thẻ"}


# ---------------- Ho so <-> 112 byte ----------------

def parse_date(value, name):
    try:
        return datetime.date.fromisoformat(value)
    except ValueError:
        raise ValueError(f"{LABELS[name]} phải có dạng năm-tháng-ngày, ví dụ 2004-11-22.")


def encode_profile(p):
    out = bytearray(PROFILE_LEN)
    for name, off, size, kind in LAYOUT:
        value = str(p.get(name, "")).strip()
        if kind in ("ascii", "utf8"):
            try:
                raw = value.encode("ascii" if kind == "ascii" else "utf-8")
            except UnicodeEncodeError:
                raise ValueError(f"{LABELS[name]} chỉ được dùng chữ không dấu và chữ số.")
            if not raw:
                raise ValueError(f"Thiếu {LABELS[name]}.")
            if len(raw) > size:
                raise ValueError(f"{LABELS[name]} vượt quá {size} byte.")
            out[off:off + len(raw)] = raw          # phan con lai da la 00
        elif kind == "date4":
            d = parse_date(value, name)
            out[off:off + 4] = d.year.to_bytes(2, "big") + bytes([d.month, d.day])
        elif kind == "type":
            if value not in ("SV", "CB"):
                raise ValueError("Loại thẻ phải là SV hoặc CB.")
            out[off] = {"SV": 1, "CB": 2}[value]
        elif kind == "days":
            days = (parse_date(value, name) - EPOCH).days
            if not 0 <= days <= 0x7FFF:
                raise ValueError("Hạn thẻ ngoài khoảng cho phép.")
            out[off:off + 2] = days.to_bytes(2, "big")
    return bytes(out)


def decode_profile(raw):
    p = {}
    for name, off, size, kind in LAYOUT:
        chunk = raw[off:off + size]
        if kind in ("ascii", "utf8"):
            p[name] = chunk.rstrip(b"\x00").decode("utf-8", errors="replace")
        elif kind == "date4":
            p[name] = datetime.date(int.from_bytes(chunk[:2], "big"), chunk[2], chunk[3]).isoformat()
        elif kind == "type":
            p[name] = {1: "SV", 2: "CB"}.get(chunk[0], "?")
        elif kind == "days":
            p[name] = (EPOCH + datetime.timedelta(days=int.from_bytes(chunk, "big"))).isoformat()
    return p


# ---------------- Gui APDU + nhat ky ----------------

def mask(apdu):
    """Che byte PIN/PUK truoc khi ghi nhat ky."""
    head = apdu[:5].hex(" ").upper()
    if len(apdu) > 5 and apdu[0] == 0x80:
        if apdu[1] == 0x11:                  # cardId 8 | PIN 6 | PUK 8
            return f"{head} {apdu[5:13].hex(' ').upper()} " + " ".join(["**"] * 14)
        if apdu[1] in (0x20, 0x21, 0x22):    # VERIFY / CHANGE / UNBLOCK
            return f"{head} " + " ".join(["**"] * (len(apdu) - 5))
    return apdu.hex(" ").upper()


def sw_text(sw1, sw2):
    sw = (sw1 << 8) | sw2
    known = {
        0x9000: "Thành công",
        0x6700: "Sai độ dài dữ liệu",
        0x6982: "Chưa xác thực PIN",
        0x6983: "Thẻ đã bị khóa",
        0x6985: "Thẻ không ở trạng thái phù hợp",
        0x6A80: "Dữ liệu không hợp lệ",
        0x6A82: "Không tìm thấy applet",
        0x6A86: "Sai tham số P1/P2",
        0x6D00: "Lệnh không được hỗ trợ",
        0x6E00: "CLA không được hỗ trợ",
    }
    if (sw & 0xFFF0) == 0x63C0:
        return f"Sai mã, còn {sw2 & 0x0F} lần thử"
    return known.get(sw, f"Thẻ trả về SW={sw:04X}")


def transmit(apdu):
    global connection, connected_reader
    if connection is None:
        raise RuntimeError("Chưa kết nối đầu đọc/thẻ.")
    now = datetime.datetime.now().strftime("%H:%M:%S")
    apdu_log.append({"time": now, "dir": ">>", "hex": mask(apdu)})
    try:
        data, sw1, sw2 = connection.transmit(list(apdu))
    except CardConnectionException:
        connection, connected_reader = None, None
        raise RuntimeError("Mất kết nối thẻ, hãy kết nối lại.")
    resp = bytes(data) + bytes([sw1, sw2])
    apdu_log.append({"time": now, "dir": "<<", "hex": resp.hex(" ").upper()})
    return bytes(data), sw1, sw2


def send(apdu):
    """Gui va bat buoc 9000; sai thi bao loi bang tieng Viet."""
    data, sw1, sw2 = transmit(apdu)
    if sw1 == 0x6C:                          # T=0: Le sai, gui lai voi Le dung
        data, sw1, sw2 = transmit(apdu[:4] + bytes([sw2]))
    if (sw1, sw2) != (0x90, 0x00):
        raise RuntimeError(sw_text(sw1, sw2))
    return data


def cmd(ins, p1=0, p2=0, data=b"", le=None):
    a = bytes([0x80, ins, p1, p2])
    if data:
        a += bytes([len(data)]) + data
    if le is not None:
        a += bytes([le])
    return a


def connect_hint(e):
    """Doi loi ket noi cua PC/SC thanh cau tieng Viet de biet phai lam gi."""
    text = str(e)
    low = text.lower()
    if any(k in low for k in ("0x80100069", "0x8010000c", "removed", "no smart card")):
        return ("Chưa thấy thẻ trong đầu đọc. Hãy bấm Debug trong JCIDE (bật Tool > IDE Option > "
                "Enable PCSC interface) rồi kết nối lại.")
    if "0x8010000b" in low or "sharing violation" in low:
        return "Đầu đọc đang bị chương trình khác giữ (ví dụ PyApduTool). Hãy đóng chương trình đó rồi kết nối lại."
    return "Không kết nối được thẻ: " + text


def ascii_digits(value, n, label):
    raw = str(value).encode("ascii", errors="replace")
    if len(raw) != n or not raw.isdigit():
        raise ValueError(f"{label} phải gồm đúng {n} chữ số.")
    return raw


def get_status():
    s = send(cmd(0x10, le=13))
    return {
        "cardId": s[0:8].hex().upper(),
        "state": s[8],
        "stateText": STATES.get(s[8], "?"),
        "tries": s[9],
        "photoLen": int.from_bytes(s[10:12], "big"),
        "pinValidated": s[12] == 1,
    }


def compress_photo(data_url):
    """Anh tu trinh duyet (data URL) -> JPEG 120x160, <= 8 KB."""
    from PIL import Image
    raw = base64.b64decode(data_url.split(",", 1)[1])
    img = Image.open(io.BytesIO(raw)).convert("RGB")
    img.thumbnail((120, 160))
    for quality in (85, 75, 65, 55, 45, 35, 25):
        buf = io.BytesIO()
        img.save(buf, "JPEG", quality=quality)
        if buf.tell() <= PHOTO_MAX:
            return buf.getvalue()
    raise ValueError("Không nén được ảnh xuống 8 KB.")


def api(fn):
    """Bao loi chung cho moi API."""
    def wrapper():
        try:
            with lock:
                return jsonify({"ok": True, **fn(request.get_json(silent=True) or {})})
        except Exception as e:
            return jsonify({"error": str(e)}), 400
    wrapper.__name__ = fn.__name__
    return wrapper


# ---------------- API ----------------

@app.get("/")
def index():
    return render_template("index.html")


@app.get("/api/readers")
def api_readers():
    try:
        return jsonify({"readers": [str(r) for r in readers()]})
    except Exception as e:
        return jsonify({"error": str(e)}), 500


@app.post("/api/connect")
@api
def api_connect(body):
    global connection, connected_reader
    chosen = next((r for r in readers() if str(r) == body.get("reader")), None)
    if chosen is None:
        raise ValueError("Không tìm thấy đầu đọc đã chọn.")
    if connection is not None:
        try:
            connection.disconnect()
        except Exception:
            pass
    connection, connected_reader = None, None
    conn = chosen.createConnection()
    try:
        conn.connect()
    except Exception as e:
        raise RuntimeError(connect_hint(e))
    connection, connected_reader = conn, str(chosen)
    try:
        send(bytes.fromhex("00 A4 04 00 07") + AID)
    except RuntimeError as e:
        connection, connected_reader = None, None
        raise RuntimeError(f"Không chọn được applet ({e}). Hãy Build rồi Debug lại project trong JCIDE.")
    return {"message": "Đã kết nối và chọn applet."}


@app.post("/api/disconnect")
@api
def api_disconnect(body):
    global connection, connected_reader
    if connection is not None:
        try:
            connection.disconnect()
        except Exception:
            pass
    connection, connected_reader = None, None
    return {"message": "Đã ngắt kết nối. Dữ liệu trong thẻ không bị xóa."}


@app.get("/api/status")
def api_status():
    with lock:
        if connection is None:
            return jsonify({"connected": False})
        try:
            return jsonify({"connected": True, "reader": connected_reader, **get_status()})
        except Exception as e:
            return jsonify({"connected": connection is not None, "error": str(e)}), 400


@app.post("/api/issue")
@api
def api_issue(body):
    """Wizard phat hanh: ISSUE_INIT -> WRITE ho so -> WRITE anh -> ISSUE_FINISH."""
    pin = ascii_digits(body.get("pin", ""), 6, "PIN")
    profile = encode_profile(body.get("profile", {}))
    photo = compress_photo(body["photo"]) if body.get("photo") else b""
    card_id = secrets.token_bytes(8)
    puk = "".join(secrets.choice("0123456789") for _ in range(8))
    send(cmd(0x11, data=card_id + pin + puk.encode()))
    send(cmd(0x30, 0x01, 0x00, profile))
    for i in range(0, len(photo), BLOCK):
        send(cmd(0x30, 0x02, i // BLOCK, photo[i:i + BLOCK]))
    send(cmd(0x14, le=0))                    # 80 14 00 00 00: dang 5 byte, an toan voi T=0
    return {"message": "Đã phát hành thẻ.", "cardId": card_id.hex().upper(), "puk": puk,
            "photoBytes": len(photo)}


@app.post("/api/verify-pin")
@api
def api_verify_pin(body):
    send(cmd(0x20, data=ascii_digits(body.get("pin", ""), 6, "PIN")))
    return {"message": "Xác thực PIN thành công."}


@app.post("/api/change-pin")
@api
def api_change_pin(body):
    old = ascii_digits(body.get("oldPin", ""), 6, "PIN cũ")
    new = ascii_digits(body.get("newPin", ""), 6, "PIN mới")
    send(cmd(0x21, data=old + new))
    return {"message": "Đổi PIN thành công. Hãy xác thực lại bằng PIN mới."}


@app.post("/api/unblock")
@api
def api_unblock(body):
    puk = ascii_digits(body.get("puk", ""), 8, "PUK")
    new = ascii_digits(body.get("newPin", ""), 6, "PIN mới")
    send(cmd(0x22, data=puk + new))
    return {"message": "Đã mở khóa và đặt PIN mới."}


@app.post("/api/read-profile")
@api
def api_read_profile(body):
    profile = decode_profile(send(cmd(0x31, 0x01, 0x00, le=PROFILE_LEN)))
    photo_len = get_status()["photoLen"]
    # Moi khoi xin dung so byte con lai (Le), tranh vong gui lai 6Cxx tren T=0
    photo = b"".join(send(cmd(0x31, 0x02, b, le=min(BLOCK, photo_len - b * BLOCK)))
                     for b in range((photo_len + BLOCK - 1) // BLOCK))
    url = "data:image/jpeg;base64," + base64.b64encode(photo).decode() if photo else None
    return {"message": "Đã đọc hồ sơ từ thẻ.", "profile": profile, "photo": url}


@app.post("/api/update-profile")
@api
def api_update_profile(body):
    current = decode_profile(send(cmd(0x31, 0x01, 0x00, le=PROFILE_LEN)))
    current.update({k: v for k, v in body.get("profile", {}).items() if v})
    send(cmd(0x30, 0x01, 0x00, encode_profile(current)))
    return {"message": "Đã cập nhật hồ sơ trên thẻ.", "profile": current}


@app.get("/api/apdu-log")
def api_apdu_log():
    return jsonify({"log": list(apdu_log)})


if __name__ == "__main__":
    # Chi mo tren may cuc bo; khong expose dich vu quan ly the ra mang.
    app.run(host="127.0.0.1", port=5000, debug=False, threaded=True)
