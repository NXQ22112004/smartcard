package StudentCanteenApplet;

import javacard.framework.*;

/*
 * StudentCanteenApplet - ban sua cho dot 1 (theo hop dong APDU muc 9.1 cua dac ta).
 * Trang thai the: 00 CHUA_PHAT_HANH -> 01 HOAT_DONG -> 02 KHOA_PIN -> 03 VO_HIEU.
 * Chu thich viet khong dau vi JCIDE bien dich voi ma hoa windows-1252.
 */
public class StudentCanteenApplet extends Applet {

    // ----- Lenh APDU (CLA = 0x80) -----
    private static final byte CLA              = (byte) 0x80;
    private static final byte INS_GET_STATUS   = (byte) 0x10;
    private static final byte INS_ISSUE_INIT   = (byte) 0x11;
    private static final byte INS_ISSUE_FINISH = (byte) 0x14;
    private static final byte INS_VERIFY_PIN   = (byte) 0x20;
    private static final byte INS_CHANGE_PIN   = (byte) 0x21;
    private static final byte INS_UNBLOCK_PIN  = (byte) 0x22;
    private static final byte INS_WRITE_DATA   = (byte) 0x30;
    private static final byte INS_READ_DATA    = (byte) 0x31;

    // ----- Trang thai the -----
    private static final byte STATE_BLANK       = (byte) 0x00;
    private static final byte STATE_ACTIVE      = (byte) 0x01;
    private static final byte STATE_PIN_BLOCKED = (byte) 0x02;
    private static final byte STATE_TERMINATED  = (byte) 0x03;

    // ----- Ma trang thai rieng -----
    private static final short SW_BLOCKED = (short) 0x6983;

    // ----- Kich thuoc -----
    private static final byte  PIN_TRIES   = (byte) 3;
    private static final byte  PIN_LENGTH  = (byte) 6;
    private static final byte  PUK_TRIES   = (byte) 5;
    private static final byte  PUK_LENGTH  = (byte) 8;
    private static final short CARD_ID_LEN = (short) 8;
    private static final short PROFILE_LEN = (short) 112;   // 7 khoi AES 16 B
    private static final short PHOTO_MAX   = (short) 8192;
    private static final short BLOCK       = (short) 240;   // boi so 16, vua 1 APDU ngan
    private static final short MAX_BLOCKS  = (short) 35;

    private static final byte P1_PROFILE = (byte) 0x01;
    private static final byte P1_PHOTO   = (byte) 0x02;

    // ----- Du lieu tren EEPROM (tao 1 lan trong constructor) -----
    private final OwnerPIN pin;
    private final OwnerPIN puk;
    private final byte[] cardId;
    private final byte[] profile;
    private final byte[] photo;
    private short photoLen;
    private byte state;
    private boolean secretsSet;   // da chay ISSUE_INIT

    protected StudentCanteenApplet() {
        pin = new OwnerPIN(PIN_TRIES, PIN_LENGTH);
        puk = new OwnerPIN(PUK_TRIES, PUK_LENGTH);
        cardId = new byte[CARD_ID_LEN];
        profile = new byte[PROFILE_LEN];
        photo = new byte[PHOTO_MAX];
        photoLen = (short) 0;
        state = STATE_BLANK;
        secretsSet = false;
        register();
    }

    public static void install(byte[] bArray, short bOffset, byte bLength) {
        new StudentCanteenApplet();
    }

    // Rut the hoac chon applet khac: bat buoc nhap lai PIN
    public void deselect() {
        pin.reset();
        puk.reset();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) {
            return;
        }
        byte[] buf = apdu.getBuffer();
        if (buf[ISO7816.OFFSET_CLA] != CLA) {
            ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        }
        switch (buf[ISO7816.OFFSET_INS]) {
            case INS_GET_STATUS:   getStatus(apdu);   break;
            case INS_ISSUE_INIT:   issueInit(apdu);   break;
            case INS_ISSUE_FINISH: issueFinish(apdu); break;
            case INS_VERIFY_PIN:   verifyPin(apdu);   break;
            case INS_CHANGE_PIN:   changePin(apdu);   break;
            case INS_UNBLOCK_PIN:  unblockPin(apdu);  break;
            case INS_WRITE_DATA:   writeData(apdu);   break;
            case INS_READ_DATA:    readData(apdu);    break;
            default: ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    // ================= Tien ich =================

    // Nhan du Lc byte, tra ve Lc
    private short receiveAll(APDU apdu) {
        byte[] buf = apdu.getBuffer();
        short lc = (short) (buf[ISO7816.OFFSET_LC] & 0xFF);
        short got = apdu.setIncomingAndReceive();
        while (got < lc) {
            short n = apdu.receiveBytes((short) (ISO7816.OFFSET_CDATA + got));
            if (n <= 0) {
                ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            }
            got = (short) (got + n);
        }
        return lc;
    }

    private void requireLength(short actual, short expected) {
        if (actual != expected) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
    }

    // Chi chap nhan chu so ASCII '0'..'9'
    private void requireDigits(byte[] b, short off, short len) {
        for (short i = 0; i < len; i++) {
            byte c = b[(short) (off + i)];
            if (c < (byte) '0' || c > (byte) '9') {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
        }
    }

    // Kiem PIN; sai thi tra 63Cx, sai lan cuoi thi khoa the va tra 6983
    private void checkPinOrThrow(byte[] buf, short off) {
        if (pin.getTriesRemaining() == 0) {
            state = STATE_PIN_BLOCKED;
            ISOException.throwIt(SW_BLOCKED);
        }
        if (!pin.check(buf, off, PIN_LENGTH)) {
            byte left = pin.getTriesRemaining();
            if (left == 0) {
                state = STATE_PIN_BLOCKED;
                ISOException.throwIt(SW_BLOCKED);
            }
            ISOException.throwIt((short) (0x63C0 | left));
        }
    }

    // Quyen doc/ghi du lieu: dang phat hanh, hoac da phat hanh va da nhap PIN
    private void requireDataAccess() {
        if (state == STATE_BLANK && secretsSet) {
            return;
        }
        if (state == STATE_ACTIVE) {
            if (!pin.isValidated()) {
                ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
            }
            return;
        }
        if (state == STATE_PIN_BLOCKED) {
            ISOException.throwIt(SW_BLOCKED);
        }
        ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
    }

    // ================= Lenh =================

    // 80 10 00 00 0D -> cardId 8 | state 1 | so lan PIN con 1 | do dai anh 2 | PIN da xac thuc 1
    private void getStatus(APDU apdu) {
        byte[] buf = apdu.getBuffer();
        Util.arrayCopyNonAtomic(cardId, (short) 0, buf, (short) 0, CARD_ID_LEN);
        buf[8] = state;
        buf[9] = pin.getTriesRemaining();
        Util.setShort(buf, (short) 10, photoLen);
        buf[12] = pin.isValidated() ? (byte) 1 : (byte) 0;
        apdu.setOutgoingAndSend((short) 0, (short) 13);
    }

    // 80 11 00 00 16 | cardId 8 | PIN 6 | PUK 8   (chi khi CHUA_PHAT_HANH)
    private void issueInit(APDU apdu) {
        if (state != STATE_BLANK) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        byte[] buf = apdu.getBuffer();
        requireLength(receiveAll(apdu), (short) 22);
        short off = ISO7816.OFFSET_CDATA;
        requireDigits(buf, (short) (off + 8), PIN_LENGTH);
        requireDigits(buf, (short) (off + 14), PUK_LENGTH);

        JCSystem.beginTransaction();
        Util.arrayCopy(buf, off, cardId, (short) 0, CARD_ID_LEN);
        pin.update(buf, (short) (off + 8), PIN_LENGTH);
        puk.update(buf, (short) (off + 14), PUK_LENGTH);
        secretsSet = true;
        JCSystem.commitTransaction();
    }

    // 80 14 00 00 [00] -> the sang HOAT_DONG; sau do khong phat hanh lai duoc
    private void issueFinish(APDU apdu) {
        if (state != STATE_BLANK || !secretsSet) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        state = STATE_ACTIVE;
    }

    // 80 20 00 00 06 | PIN 6  -> 9000 / 63Cx / 6983
    private void verifyPin(APDU apdu) {
        if (state == STATE_PIN_BLOCKED) {
            ISOException.throwIt(SW_BLOCKED);
        }
        if (state != STATE_ACTIVE) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        byte[] buf = apdu.getBuffer();
        requireLength(receiveAll(apdu), PIN_LENGTH);
        checkPinOrThrow(buf, ISO7816.OFFSET_CDATA);
    }

    // 80 21 00 00 0C | PIN cu 6 | PIN moi 6  -> 9000 / 63Cx / 6983
    private void changePin(APDU apdu) {
        if (state == STATE_PIN_BLOCKED) {
            ISOException.throwIt(SW_BLOCKED);
        }
        if (state != STATE_ACTIVE) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        byte[] buf = apdu.getBuffer();
        requireLength(receiveAll(apdu), (short) 12);
        short newOff = (short) (ISO7816.OFFSET_CDATA + PIN_LENGTH);
        requireDigits(buf, newOff, PIN_LENGTH);
        checkPinOrThrow(buf, ISO7816.OFFSET_CDATA);
        pin.update(buf, newOff, PIN_LENGTH);   // update() xoa co da xac thuc: phai nhap lai PIN moi
    }

    // 80 22 00 00 0E | PUK 8 | PIN moi 6  -> 9000 / 63Cx / 6983 (sai PUK 5 lan: VO_HIEU)
    private void unblockPin(APDU apdu) {
        if (state != STATE_ACTIVE && state != STATE_PIN_BLOCKED) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        byte[] buf = apdu.getBuffer();
        requireLength(receiveAll(apdu), (short) 14);
        short off = ISO7816.OFFSET_CDATA;
        requireDigits(buf, (short) (off + PUK_LENGTH), PIN_LENGTH);

        if (puk.getTriesRemaining() == 0) {
            state = STATE_TERMINATED;
            ISOException.throwIt(SW_BLOCKED);
        }
        if (!puk.check(buf, off, PUK_LENGTH)) {
            byte left = puk.getTriesRemaining();
            if (left == 0) {
                state = STATE_TERMINATED;
                ISOException.throwIt(SW_BLOCKED);
            }
            ISOException.throwIt((short) (0x63C0 | left));
        }
        JCSystem.beginTransaction();
        pin.update(buf, (short) (off + PUK_LENGTH), PIN_LENGTH);  // dat PIN moi, tra so lan thu ve 3
        state = STATE_ACTIVE;
        JCSystem.commitTransaction();
        puk.reset();
    }

    // P1 = 01: ho so, Lc = 70 (112 B), P2 = 00
    // P1 = 02: anh, P2 = so thu tu khoi, Lc <= F0 (240 B)
    private void writeData(APDU apdu) {
        requireDataAccess();
        byte[] buf = apdu.getBuffer();
        byte p1 = buf[ISO7816.OFFSET_P1];
        short block = (short) (buf[ISO7816.OFFSET_P2] & 0xFF);
        short len = receiveAll(apdu);

        if (p1 == P1_PROFILE) {
            if (block != 0) {
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
            }
            requireLength(len, PROFILE_LEN);
            Util.arrayCopy(buf, ISO7816.OFFSET_CDATA, profile, (short) 0, PROFILE_LEN);  // arrayCopy la nguyen tu
            return;
        }
        if (p1 == P1_PHOTO) {
            if (block >= MAX_BLOCKS) {                       // kiem truoc khi nhan de tranh tran short
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
            }
            if (len == 0 || len > BLOCK) {
                ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            }
            short off = (short) (block * BLOCK);
            if ((short) (off + len) > PHOTO_MAX) {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
            JCSystem.beginTransaction();
            Util.arrayCopy(buf, ISO7816.OFFSET_CDATA, photo, off, len);
            if (block == 0) {
                photoLen = len;                              // khoi 0 = bat dau anh moi
            } else if ((short) (off + len) > photoLen) {
                photoLen = (short) (off + len);
            }
            JCSystem.commitTransaction();
            return;
        }
        ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
    }

    private void readData(APDU apdu) {
        requireDataAccess();
        byte[] buf = apdu.getBuffer();
        byte p1 = buf[ISO7816.OFFSET_P1];
        short block = (short) (buf[ISO7816.OFFSET_P2] & 0xFF);

        if (p1 == P1_PROFILE) {
            if (block != 0) {
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
            }
            send(apdu, profile, (short) 0, PROFILE_LEN);
            return;
        }
        if (p1 == P1_PHOTO) {
            if (block >= MAX_BLOCKS) {
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
            }
            short off = (short) (block * BLOCK);
            if (off >= photoLen) {
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
            }
            short len = (short) (photoLen - off);
            if (len > BLOCK) {
                len = BLOCK;
            }
            send(apdu, photo, off, len);
            return;
        }
        ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
    }

    private void send(APDU apdu, byte[] src, short off, short len) {
        apdu.setOutgoing();
        apdu.setOutgoingLength(len);
        apdu.sendBytesLong(src, off, len);
    }
}
