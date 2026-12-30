package canteen;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.OwnerPIN;
import javacard.framework.Util;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import javacard.security.KeyPair;
import javacard.security.RSAPublicKey;
import javacard.security.Signature;

/**
 * THE CAN TIN TRUONG - applet duy nhat tren the.
 *
 * Ban nay la PHAN NEN (mang 1): khung nhan lenh, vong doi the, phat hanh the.
 * Bang lenh day du: docs/APDU.md. Lenh cua mang 2-5 da giu san ma INS,
 * hien tra ve 6D00 cho den khi duoc viet.
 *
 * Viet theo Java Card 2.2.2: chi dung byte/short, moi doi tuong tao trong constructor.
 * Chu thich khong dau de JCIDE mo khong bi loi font.
 *
 * AID goi:    F0 43 41 4E 54 45 45 4E       (F0 + "CANTEEN")
 * AID applet: F0 43 41 4E 54 45 45 4E 01
 */
public class CanteenApplet extends Applet {

    /** Phien ban bang APDU: 1.0. Doi bang lenh thi phai tang so nay. */
    static final byte PROTOCOL_VERSION = (byte) 0x10;

    static final byte CLA_CANTEEN = (byte) 0x80;

    // ---- Mang 1: vong doi the ----
    static final byte INS_GET_STATUS     = (byte) 0x10;
    static final byte INS_ISSUE_INIT     = (byte) 0x11;
    static final byte INS_SET_SCHOOL_KEY = (byte) 0x12;
    static final byte INS_GET_PUBLIC_KEY = (byte) 0x13;
    static final byte INS_ISSUE_FINISH   = (byte) 0x14;
    static final byte INS_TERMINATE      = (byte) 0xF0;

    // ---- Trang thai the (byte 1 cua GET_STATUS) ----
    static final byte STATE_BLANK       = (byte) 0x00;
    static final byte STATE_ACTIVE      = (byte) 0x01;
    static final byte STATE_PIN_BLOCKED = (byte) 0x02;
    static final byte STATE_TERMINATED  = (byte) 0x03;

    // ---- Cac buoc phat hanh da xong (byte 2 cua GET_STATUS) ----
    static final byte STEP_INIT       = (byte) 0x01;
    static final byte STEP_SCHOOL_KEY = (byte) 0x02;
    /** Buoc bat buoc truoc ISSUE_FINISH. Mang 3 se them buoc ghi ho so (0x04). */
    static final byte STEPS_REQUIRED  = (byte) (STEP_INIT | STEP_SCHOOL_KEY);

    // ---- Ma loi rieng: ISO 7816-4 danh dai 9XXX (tru 9000) cho ung dung ----
    static final short SW_BAD_SCHOOL_SIGNATURE = (short) 0x9404;

    /** Nhan dau thong diep truong ky cho lenh TERMINATE. */
    static final byte TAG_TERMINATE = (byte) 'X';

    static final byte PIN_LEN   = (byte) 6;
    static final byte PIN_TRIES = (byte) 3;
    static final byte PUK_LEN   = (byte) 8;
    static final byte PUK_TRIES = (byte) 5;

    static final short CARD_ID_LEN = (short) 8;
    static final short RSA_LEN     = (short) 128;
    static final short EXP_MAX     = (short) 4;
    static final short INIT_LEN    = (short) (CARD_ID_LEN + PIN_LEN + PUK_LEN);
    static final short STATUS_LEN  = (short) 17;
    static final short RAM_LEN     = (short) 256;

    // ---- Luu ben (EEPROM): con nguyen khi rut the ----
    private byte storedState;
    private byte steps;
    private short counter;
    private short photoLen;
    private final byte[] cardId;
    private final OwnerPIN pin;
    private final OwnerPIN puk;
    private final KeyPair cardKeys;
    private final RSAPublicKey schoolKey;
    private final Signature rsa;

    // ---- Tam (RAM): mat khi rut the hoac chon applet khac ----
    private final byte[] ram;

    private CanteenApplet() {
        storedState = STATE_BLANK;
        cardId = new byte[CARD_ID_LEN];
        pin = new OwnerPIN(PIN_TRIES, PIN_LEN);
        puk = new OwnerPIN(PUK_TRIES, PUK_LEN);
        cardKeys = newCardKeys();
        schoolKey = (RSAPublicKey) KeyBuilder.buildKey(
                KeyBuilder.TYPE_RSA_PUBLIC, KeyBuilder.LENGTH_RSA_1024, false);
        rsa = Signature.getInstance(Signature.ALG_RSA_SHA_PKCS1, false);
        ram = JCSystem.makeTransientByteArray(RAM_LEN, JCSystem.CLEAR_ON_DESELECT);
    }

    /** Uu tien khoa dang CRT (ky nhanh hon); chip khong ho tro thi dung dang thuong. */
    private static KeyPair newCardKeys() {
        try {
            return new KeyPair(KeyPair.ALG_RSA_CRT, KeyBuilder.LENGTH_RSA_1024);
        } catch (CryptoException e) {
            return new KeyPair(KeyPair.ALG_RSA, KeyBuilder.LENGTH_RSA_1024);
        }
    }

    public static void install(byte[] bArray, short bOffset, byte bLength) {
        new CanteenApplet().register(bArray, (short) (bOffset + 1), bArray[bOffset]);
    }

    public void deselect() {
        pin.reset();
        puk.reset();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) {
            return;
        }
        byte[] buf = apdu.getBuffer();
        if (buf[ISO7816.OFFSET_CLA] != CLA_CANTEEN) {
            ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        }
        switch (buf[ISO7816.OFFSET_INS]) {
            case INS_GET_STATUS:     getStatus(apdu);    break;
            case INS_ISSUE_INIT:     issueInit(apdu);    break;
            case INS_SET_SCHOOL_KEY: setSchoolKey(apdu); break;
            case INS_GET_PUBLIC_KEY: getPublicKey(apdu); break;
            case INS_ISSUE_FINISH:   issueFinish(apdu);  break;
            case INS_TERMINATE:      terminate(apdu);    break;
            // Mang 2: 20-23, mang 3: 30-32, mang 4: 50, mang 5: 40-44 -> them case tai day
            default:
                ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    // =================================================================
    //  VONG DOI THE
    // =================================================================

    /**
     * Trang thai hien tai. KHOA_PIN va VO_HIEU (sai PUK 5 lan) duoc SUY RA tu bo dem
     * cua OwnerPIN, khong luu rieng: rut the dung luc sai PIN cung khong lam lech.
     */
    private byte currentState() {
        if (storedState == STATE_ACTIVE) {
            if (puk.getTriesRemaining() == 0) {
                return STATE_TERMINATED;
            }
            if (pin.getTriesRemaining() == 0) {
                return STATE_PIN_BLOCKED;
            }
        }
        return storedState;
    }

    private void requireBlank() {
        if (storedState != STATE_BLANK) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    private void requireStep(byte step) {
        if ((byte) (steps & step) != step) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    /**
     * 10 GET_STATUS - luon dung duoc, khong can PIN.
     * Tra ve 17 byte: phien ban 1 | trang thai 1 | buoc phat hanh 1 | luot PIN 1 |
     * luot PUK 1 | counter 2 | do dai anh 2 | cardId 8
     */
    private void getStatus(APDU apdu) {
        requireP1P2Zero(apdu);
        ram[0] = PROTOCOL_VERSION;
        ram[1] = currentState();
        ram[2] = steps;
        ram[3] = pin.getTriesRemaining();
        ram[4] = puk.getTriesRemaining();
        Util.setShort(ram, (short) 5, counter);
        Util.setShort(ram, (short) 7, photoLen);
        Util.arrayCopyNonAtomic(cardId, (short) 0, ram, (short) 9, CARD_ID_LEN);
        send(apdu, STATUS_LEN);
    }

    /**
     * 11 ISSUE_INIT - cardId 8 | PIN 6 | PUK 8. Sinh cap khoa RSA ngay tren the.
     * Goi lai duoc khi the con trang: phat hanh do dang thi lam lai tu dau.
     * Co buoc (steps) xoa truoc, ghi sau cung: mat dien giua chung thi the coi nhu chua lam.
     */
    private void issueInit(APDU apdu) {
        requireBlank();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), INIT_LEN);
        requireDigits(CARD_ID_LEN, (short) (PIN_LEN + PUK_LEN));

        steps = 0;
        cardKeys.genKeyPair();
        Util.arrayCopy(ram, (short) 0, cardId, (short) 0, CARD_ID_LEN);
        pin.update(ram, CARD_ID_LEN, PIN_LEN);
        puk.update(ram, (short) (CARD_ID_LEN + PIN_LEN), PUK_LEN);
        steps = STEP_INIT;
        wipe();
    }

    /** 12 SET_SCHOOL_KEY - modulus 128 | exponent 1..4: khoa cong khai cua truong. */
    private void setSchoolKey(APDU apdu) {
        requireBlank();
        requireP1P2Zero(apdu);
        requireStep(STEP_INIT);
        short len = receive(apdu);
        if (len <= RSA_LEN || len > (short) (RSA_LEN + EXP_MAX)) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        steps = STEP_INIT;
        schoolKey.setModulus(ram, (short) 0, RSA_LEN);
        schoolKey.setExponent(ram, RSA_LEN, (short) (len - RSA_LEN));
        steps = (byte) (STEP_INIT | STEP_SCHOOL_KEY);
    }

    /** 13 GET_PUBLIC_KEY - tra ve modulus 128 | exponent: khoa cong khai cua the. */
    private void getPublicKey(APDU apdu) {
        requireP1P2Zero(apdu);
        requireStep(STEP_INIT);
        RSAPublicKey key = (RSAPublicKey) cardKeys.getPublic();
        short len = key.getModulus(ram, (short) 0);
        len += key.getExponent(ram, len);
        send(apdu, len);
    }

    /** 14 ISSUE_FINISH - khoa vinh vien cac lenh phat hanh, the sang HOAT_DONG. */
    private void issueFinish(APDU apdu) {
        requireBlank();
        requireP1P2Zero(apdu);
        requireStep(STEPS_REQUIRED);
        storedState = STATE_ACTIVE;
    }

    /** F0 TERMINATE - chu ky truong 128 tren 'X' | cardId 8 | counter 2. Khong the quay lai. */
    private void terminate(APDU apdu) {
        if (storedState != STATE_ACTIVE) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), RSA_LEN);
        short off = RSA_LEN;
        ram[off++] = TAG_TERMINATE;
        off = Util.arrayCopyNonAtomic(cardId, (short) 0, ram, off, CARD_ID_LEN);
        off = Util.setShort(ram, off, counter);
        requireSchoolSignature(RSA_LEN, (short) (off - RSA_LEN), (short) 0);
        storedState = STATE_TERMINATED;
    }

    // =================================================================
    //  TIEN ICH DUNG CHUNG (cac mang sau dung lai)
    // =================================================================

    /** Kiem chu ky cua truong tren ram[msgOff..], chu ky nam o ram[sigOff..]. */
    private void requireSchoolSignature(short msgOff, short msgLen, short sigOff) {
        rsa.init(schoolKey, Signature.MODE_VERIFY);
        if (!rsa.verify(ram, msgOff, msgLen, ram, sigOff, RSA_LEN)) {
            ISOException.throwIt(SW_BAD_SCHOOL_SIGNATURE);
        }
    }

    /** Nhan tron du lieu lenh vao ram[] (bo dem APDU co the chi 133 byte nen phai lap). */
    private short receive(APDU apdu) {
        byte[] buf = apdu.getBuffer();
        short total = (short) (buf[ISO7816.OFFSET_LC] & 0xFF);
        short read = apdu.setIncomingAndReceive();
        short pos = 0;
        while (read > 0) {
            pos = Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, ram, pos, read);
            read = apdu.receiveBytes(ISO7816.OFFSET_CDATA);
        }
        requireLength(pos, total);
        return total;
    }

    /** Gui ram[0..len) ve phan mem. */
    private void send(APDU apdu, short len) {
        apdu.setOutgoing();
        apdu.setOutgoingLength(len);
        apdu.sendBytesLong(ram, (short) 0, len);
    }

    /** Xoa RAM sau khi dung PIN/PUK. */
    private void wipe() {
        Util.arrayFillNonAtomic(ram, (short) 0, RAM_LEN, (byte) 0);
    }

    private static void requireLength(short actual, short expected) {
        if (actual != expected) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
    }

    private static void requireP1P2Zero(APDU apdu) {
        if (Util.getShort(apdu.getBuffer(), ISO7816.OFFSET_P1) != 0) {
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
    }

    /** PIN va PUK phai la chu so ASCII '0'..'9'. */
    private void requireDigits(short off, short len) {
        short end = (short) (off + len);
        for (; off < end; off++) {
            if (ram[off] < (byte) '0' || ram[off] > (byte) '9') {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
        }
    }
}
