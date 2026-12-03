from flask import Flask, render_template, request, jsonify
from smartcard.System import readers
from smartcard.Exceptions import NoCardException, CardConnectionException
import threading

app = Flask(__name__)
lock = threading.RLock()
connection = None
connected_reader = None

AID = bytes.fromhex("11 22 33 44 55 00 00")
FIELDS = {
    "studentID": (1, "Mã sinh viên", 20),
    "studentName": (2, "Họ và tên", 40),
    "phone": (3, "Số điện thoại", 15),
    "address": (4, "Địa chỉ", 60),
    "cardID": (5, "Mã thẻ", 20),
}

def sw_text(sw1, sw2):
    sw = (sw1 << 8) | sw2
    known = {
        0x9000: "Thành công",
        0x6982: "Chưa xác thực PIN",
        0x6983: "Thẻ/PIN đã bị khóa",
        0x6985: "Điều kiện thao tác chưa thỏa mãn",
        0x6A80: "Dữ liệu không hợp lệ",
        0x6A82: "Không tìm thấy applet",
        0x6D00: "Lệnh INS không được hỗ trợ",
        0x6E00: "CLA không được hỗ trợ",
        0x6700: "Sai độ dài dữ liệu",
    }
    if (sw & 0xFFF0) == 0x63C0:
        return f"PIN sai, còn {sw2 & 0x0F} lần thử"
    if sw == 0x6C00 or (sw & 0xFF00) == 0x6C00:
        return f"Độ dài Le chưa đúng, cần {sw2} byte"
    return known.get(sw, f"Thẻ trả về SW={sw1:02X}{sw2:02X}")

def transmit(apdu):
    global connection
    if connection is None:
        raise RuntimeError("Chưa kết nối đầu đọc/thẻ.")
    data, sw1, sw2 = connection.transmit(list(apdu))
    return bytes(data), sw1, sw2

def select_applet():
    data, sw1, sw2 = transmit(bytes.fromhex("00 A4 04 00 07") + AID)
    if (sw1, sw2) != (0x90, 0x00):
        raise RuntimeError("Không chọn được applet: " + sw_text(sw1, sw2))

def require_ok(data, sw1, sw2):
    if (sw1, sw2) != (0x90, 0x00):
        raise RuntimeError(sw_text(sw1, sw2))
    return data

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
def api_connect():
    global connection, connected_reader
    body = request.get_json(force=True)
    wanted = body.get("reader", "")
    with lock:
        try:
            available = readers()
            chosen = next((r for r in available if str(r) == wanted), None)
            if chosen is None:
                return jsonify({"error": "Không tìm thấy đầu đọc đã chọn. Hãy tải lại danh sách đầu đọc."}), 400
            if connection is not None:
                try:
                    connection.disconnect()
                except Exception:
                    pass
            connection = chosen.createConnection()
            connection.connect()
            connected_reader = str(chosen)
            select_applet()
            return jsonify({"ok": True, "reader": connected_reader, "message": "Đã kết nối và chọn applet."})
        except Exception as e:
            connection = None
            connected_reader = None
            return jsonify({"error": str(e)}), 400

@app.post("/api/disconnect")
def api_disconnect():
    global connection, connected_reader
    with lock:
        try:
            if connection is not None:
                connection.disconnect()
        except Exception:
            pass
        connection = None
        connected_reader = None
    return jsonify({"ok": True, "message": "Đã ngắt kết nối. Dữ liệu trong thẻ không bị xóa."})

@app.get("/api/status")
def api_status():
    with lock:
        try:
            if connection is None:
                return jsonify({"connected": False})
            # INS 07: response [initialized, blocked]
            data, sw1, sw2 = transmit(bytes.fromhex("80 07 00 00 02"))
            require_ok(data, sw1, sw2)
            if len(data) != 2:
                raise RuntimeError("Phản hồi trạng thái thẻ không đủ 2 byte.")
            p, s1, s2 = transmit(bytes.fromhex("80 06 00 00 03"))
            require_ok(p, s1, s2)
            return jsonify({
                "connected": True,
                "reader": connected_reader,
                "initialized": data[0] == 1,
                "blocked": data[1] == 1,
                "tries": p[0],
                "pin_validated": p[1] == 1,
                "pin_blocked": p[2] == 1
            })
        except Exception as e:
            return jsonify({"connected": connection is not None, "error": str(e)}), 400

@app.post("/api/verify-pin")
def api_verify_pin():
    pin = request.get_json(force=True).get("pin", "")
    try:
        raw = pin.encode("ascii")
        if len(raw) != 6 or not raw.isdigit():
            raise ValueError("PIN phải gồm đúng 6 chữ số.")
        with lock:
            data, sw1, sw2 = transmit(bytes([0x80, 0x04, 0x00, 0x00, len(raw)]) + raw)
            require_ok(data, sw1, sw2)
        return jsonify({"ok": True, "message": "Xác thực PIN thành công."})
    except Exception as e:
        return jsonify({"error": str(e)}), 400

@app.post("/api/set-info")
def api_set_info():
    body = request.get_json(force=True)
    keys = ["studentID", "studentName", "phone", "address", "cardID"]
    try:
        values = [str(body.get(k, "")).strip() for k in keys]
        if any(not v for v in values):
            raise ValueError("Không được để trống trường thông tin nào.")
        encoded = []
        for key, value in zip(keys, values):
            b = value.encode("utf-8")
            max_len = FIELDS[key][2]
            if len(b) > max_len:
                raise ValueError(f"{FIELDS[key][1]} vượt quá {max_len} byte UTF-8.")
            if b"|" in b:
                raise ValueError("Nội dung không được chứa ký tự |.")
            encoded.append(b)
        payload = b"|".join(encoded)
        if len(payload) > 200:
            raise ValueError("Tổng dữ liệu vượt giới hạn applet.")
        apdu = bytes([0x80, 0x01, 0x00, 0x00, len(payload)]) + payload
        with lock:
            data, sw1, sw2 = transmit(apdu)
            require_ok(data, sw1, sw2)
        return jsonify({"ok": True, "message": "Đã ghi thông tin vào bộ nhớ thẻ."})
    except Exception as e:
        return jsonify({"error": str(e)}), 400

@app.post("/api/read-info")
def api_read_info():
    result = {}
    try:
        with lock:
            for key, (field_id, label, max_len) in FIELDS.items():
                apdu = bytes([0x80, 0x02, field_id, 0x00, 0x00])
                data, sw1, sw2 = transmit(apdu)
                # Applet/simulator may return 6Cxx when Le=00; retry using the indicated length.
                if sw1 == 0x6C:
                    apdu = bytes([0x80, 0x02, field_id, 0x00, sw2])
                    data, sw1, sw2 = transmit(apdu)
                require_ok(data, sw1, sw2)
                try:
                    result[key] = data.decode("utf-8")
                except UnicodeDecodeError:
                    result[key] = data.decode("latin-1")
        return jsonify({"ok": True, "info": result, "message": "Đã đọc thông tin từ thẻ."})
    except Exception as e:
        return jsonify({"error": str(e)}), 400

@app.post("/api/update-info")
def api_update_info():
    body = request.get_json(force=True)
    key = body.get("field")
    value = str(body.get("value", "")).strip()
    if key not in FIELDS:
        return jsonify({"error": "Trường dữ liệu không hợp lệ."}), 400
    field_id, label, max_len = FIELDS[key]
    try:
        raw = value.encode("utf-8")
        if not raw or len(raw) > max_len:
            raise ValueError(f"{label} phải có từ 1 đến {max_len} byte UTF-8.")
        if b"|" in raw:
            raise ValueError("Nội dung không được chứa ký tự |.")
        apdu = bytes([0x80, 0x03, field_id, 0x00, len(raw)]) + raw
        with lock:
            data, sw1, sw2 = transmit(apdu)
            require_ok(data, sw1, sw2)
        return jsonify({"ok": True, "message": f"Đã cập nhật {label} trên thẻ."})
    except Exception as e:
        return jsonify({"error": str(e)}), 400

@app.post("/api/change-pin")
def api_change_pin():
    body = request.get_json(force=True)
    old_pin, new_pin = body.get("oldPin", ""), body.get("newPin", "")
    try:
        old_b, new_b = old_pin.encode("ascii"), new_pin.encode("ascii")
        if len(old_b) != 6 or len(new_b) != 6 or not old_b.isdigit() or not new_b.isdigit():
            raise ValueError("PIN cũ và PIN mới phải gồm đúng 6 chữ số.")
        apdu = bytes([0x80, 0x05, 0x00, 0x00, 12]) + old_b + new_b
        with lock:
            data, sw1, sw2 = transmit(apdu)
            require_ok(data, sw1, sw2)
        return jsonify({"ok": True, "message": "Đổi PIN thành công."})
    except Exception as e:
        return jsonify({"error": str(e)}), 400

@app.post("/api/unblock")
def api_unblock():
    key = request.get_json(force=True).get("adminKey", "")
    try:
        raw = key.encode("ascii")
        if len(raw) != 9:
            raise ValueError("Mã quản trị demo phải có đúng 9 ký tự.")
        apdu = bytes([0x80, 0x08, 0x00, 0x00, len(raw)]) + raw
        with lock:
            data, sw1, sw2 = transmit(apdu)
            require_ok(data, sw1, sw2)
        return jsonify({"ok": True, "message": "Đã mở khóa PIN."})
    except Exception as e:
        return jsonify({"error": str(e)}), 400

if __name__ == "__main__":
    # Chỉ mở trên máy cục bộ; không expose dịch vụ quản lý thẻ ra mạng.
    app.run(host="127.0.0.1", port=5000, debug=False, threaded=True)
