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
 * Da co: vong doi the (mang 1), PIN va PUK (mang 2), ghi/doc ho so va anh (mang 3,
 * CHUA ma hoa - AES la viec cua dot 2). Bang lenh day du: docs/APDU.md.
 * Lenh chua viet da giu san ma INS, hien tra ve 6D00.
 *
 * Viet theo Java Card 2.2.2: chi dung byte/short, moi doi tuong tao trong constructor.
 * Chu thich khong dau de JCIDE mo khong bi loi font.
 *
 * AID goi:    F0 43 41 4E 54 45 45 4E       (F0 + "CANTEEN")
 * AID applet: F0 43 41 4E 54 45 45 4E 01
 */
public class CanteenApplet extends Applet {

    /** Phien ban bang APDU: 1.1. Doi bang lenh thi phai tang so nay. */
    static final byte PROTOCOL_VERSION = (byte) 0x11;

    static final byte CLA_CANTEEN = (byte) 0x80;

    // ---- Mang 1: vong doi the ----
    static final byte INS_GET_STATUS     = (byte) 0x10;
    static final byte INS_ISSUE_INIT     = (byte) 0x11;
    static final byte INS_SET_SCHOOL_KEY = (byte) 0x12;
    static final byte INS_GET_PUBLIC_KEY = (byte) 0x13;
    static final byte INS_ISSUE_FINISH   = (byte) 0x14;
    static final byte INS_TERMINATE      = (byte) 0xF0;

    // ---- Mang 2: PIN va PUK ----
    static final byte INS_VERIFY_PIN  = (byte) 0x20;
    static final byte INS_CHANGE_PIN  = (byte) 0x21;
    static final byte INS_UNBLOCK_PIN = (byte) 0x22;
    static final byte INS_LOGOUT      = (byte) 0x23;

    // ---- Mang 3: ho so va anh ----
    static final byte INS_WRITE_DATA = (byte) 0x30;
    static final byte INS_READ_DATA  = (byte) 0x31;
    /** P1 cua WRITE_DATA va READ_DATA. */
    static final byte P1_PROFILE      = (byte) 0x01;
    static final byte P1_PHOTO        = (byte) 0x02;
    static final byte P1_PHOTO_COMMIT = (byte) 0x03;

    // ---- Trang thai the (byte 1 cua GET_STATUS) ----
    static final byte STATE_BLANK       = (byte) 0x00;
    static final byte STATE_ACTIVE      = (byte) 0x01;
    static final byte STATE_PIN_BLOCKED = (byte) 0x02;
    static final byte STATE_TERMINATED  = (byte) 0x03;

    // ---- Cac buoc phat hanh da xong (byte 2 cua GET_STATUS) ----
    static final byte STEP_INIT       = (byte) 0x01;
    static final byte STEP_SCHOOL_KEY = (byte) 0x02;
    static final byte STEP_PROFILE    = (byte) 0x04;
    /** Buoc bat buoc truoc ISSUE_FINISH. Anh khong bat buoc. */
    static final byte STEPS_REQUIRED  = (byte) (STEP_INIT | STEP_SCHOOL_KEY | STEP_PROFILE);

    /** 63Cx: sai PIN hoac PUK, con x lan. */
    static final short SW_WRONG_PIN = (short) 0x63C0;
    /** 6983: PIN dang bi khoa. */
    static final short SW_BLOCKED   = ISO7816.SW_FILE_INVALID;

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

    /** Moi do dai deu la boi so 16 de dot 2 gan AES vao khong phai sua bo cuc. */
    static final short PROFILE_LEN = (short) 112;
    static final short BLOCK_LEN   = (short) 240;
    static final short PHOTO_MAX   = (short) 8192;
    static final short AES_BLOCK   = (short) 16;

    // ---- Luu ben (EEPROM): con nguyen khi rut the ----
    private byte storedState;
    private byte steps;
    private short counter;
    private short photoLen;
    private final byte[] cardId;
    private final byte[] profile;
    private final byte[] photo;
    private final OwnerPIN pin;
    private final OwnerPIN puk;
    private final KeyPair cardKeys;
    private final RSAPublicKey schoolKey;
    private final Signature rsa;

    // ---- Tam (RAM): mat khi rut the hoac chon applet khac ----
    private final byte[] ram;
    /** [0]: so byte anh da ghi lien mach tu khoi 0. */
    private final short[] photoWritten;

    private CanteenApplet() {
        storedState = STATE_BLANK;
        cardId = new byte[CARD_ID_LEN];
        profile = new byte[PROFILE_LEN];
        photo = new byte[PHOTO_MAX];
        pin = new OwnerPIN(PIN_TRIES, PIN_LEN);
        puk = new OwnerPIN(PUK_TRIES, PUK_LEN);
        cardKeys = newCardKeys();
        schoolKey = (RSAPublicKey) KeyBuilder.buildKey(
                KeyBuilder.TYPE_RSA_PUBLIC, KeyBuilder.LENGTH_RSA_1024, false);
        rsa = Signature.getInstance(Signature.ALG_RSA_SHA_PKCS1, false);
        ram = JCSystem.makeTransientByteArray(RAM_LEN, JCSystem.CLEAR_ON_DESELECT);
        photoWritten = JCSystem.makeTransientShortArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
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
            case INS_VERIFY_PIN:     verifyPin(apdu);    break;
            case INS_CHANGE_PIN:     changePin(apdu);    break;
            case INS_UNBLOCK_PIN:    unblockPin(apdu);   break;
            case INS_LOGOUT:         logout(apdu);       break;
            case INS_WRITE_DATA:     writeData(apdu);    break;
            case INS_READ_DATA:      readData(apdu);     break;
            // Dot 2: 32 SET_PHONE, 50 INTERNAL_AUTH; dot 3: 40-44 vi tien -> them case tai day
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

    /** The dang dung duoc. Khoa PIN tra 6983, trang hoac vo hieu tra 6985. */
    private void requireActive() {
        byte state = currentState();
        if (state == STATE_PIN_BLOCKED) {
            ISOException.throwIt(SW_BLOCKED);
        }
        if (state != STATE_ACTIVE) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    private void requirePin() {
        requireActive();
        if (!pin.isValidated()) {
            ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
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
        photoLen = 0;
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
        steps &= (byte) ~STEP_SCHOOL_KEY;
        schoolKey.setModulus(ram, (short) 0, RSA_LEN);
        schoolKey.setExponent(ram, RSA_LEN, (short) (len - RSA_LEN));
        steps |= STEP_SCHOOL_KEY;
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
    //  PIN VA PUK
    // =================================================================

    /** 20 VERIFY_PIN - PIN 6. Dung thi mo phien den khi rut the hoac LOGOUT. */
    private void verifyPin(APDU apdu) {
        requireActive();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), PIN_LEN);
        requireDigits((short) 0, PIN_LEN);
        boolean ok = pin.check(ram, (short) 0, PIN_LEN);
        wipe();
        if (!ok) {
            throwWrong(pin);
        }
    }

    /** 21 CHANGE_PIN - PIN cu 6 | PIN moi 6. Xong thi phai nhap lai bang PIN moi. */
    private void changePin(APDU apdu) {
        requireActive();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), (short) (PIN_LEN + PIN_LEN));
        replacePin(pin, PIN_LEN);
    }

    /**
     * 22 UNBLOCK_PIN - PUK 8 | PIN moi 6. Dung khi the bi khoa hoac chu the quen PIN.
     * Sai PUK 5 lan thi the vo hieu vinh vien (xem currentState).
     */
    private void unblockPin(APDU apdu) {
        if (currentState() != STATE_PIN_BLOCKED) {
            requireActive();
        }
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), (short) (PUK_LEN + PIN_LEN));
        replacePin(puk, PUK_LEN);
    }

    /** ram = ma dang giu | PIN moi. Kiem ma truoc, dung moi thay PIN. */
    private void replacePin(OwnerPIN secret, byte secretLen) {
        requireDigits((short) 0, (short) (secretLen + PIN_LEN));
        boolean ok = secret.check(ram, (short) 0, secretLen);
        if (ok) {
            pin.update(ram, secretLen, PIN_LEN);   // dat lai so luot thu, dong phien PIN
            puk.reset();
        }
        wipe();
        if (!ok) {
            throwWrong(secret);
        }
    }

    /** 23 LOGOUT - dong phien PIN ma khong can rut the. */
    private void logout(APDU apdu) {
        requireActive();
        requireP1P2Zero(apdu);
        pin.reset();
    }

    private static void throwWrong(OwnerPIN secret) {
        ISOException.throwIt((short) (SW_WRONG_PIN | secret.getTriesRemaining()));
    }

    // =================================================================
    //  HO SO VA ANH
    // =================================================================

    /**
     * 30 WRITE_DATA - dot 1 chi ghi luc phat hanh (the trang, da INIT).
     * P1=01 ho so 112 | P1=02 P2=so khoi: anh, toi da 240, chia het cho 16 |
     * P1=03 tong do dai anh 2: chot anh.
     */
    private void writeData(APDU apdu) {
        requireBlank();
        requireStep(STEP_INIT);
        byte[] buf = apdu.getBuffer();
        short block = (short) (buf[ISO7816.OFFSET_P2] & 0xFF);
        switch (buf[ISO7816.OFFSET_P1]) {
            case P1_PROFILE:
                requireBlock(block, (short) 1);
                requireLength(receive(apdu), PROFILE_LEN);
                steps &= (byte) ~STEP_PROFILE;
                Util.arrayCopy(ram, (short) 0, profile, (short) 0, PROFILE_LEN);
                steps |= STEP_PROFILE;
                break;
            case P1_PHOTO:
                writePhotoBlock(apdu, block);
                break;
            case P1_PHOTO_COMMIT:
                requireBlock(block, (short) 1);
                requireLength(receive(apdu), (short) 2);
                commitPhoto(Util.getShort(ram, (short) 0));
                break;
            default:
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
    }

    /**
     * Khoi phai ghi lan luot tu 0. Ghi khoi 0 thi anh cu mat hieu luc; dut giua chung
     * thi do dai van bang 0, khong bao gio hien anh hong.
     */
    private void writePhotoBlock(APDU apdu, short block) {
        requireBlock(block, blocks(PHOTO_MAX));
        short len = receive(apdu);
        short off = (short) (block * BLOCK_LEN);
        if (len == 0 || len > BLOCK_LEN || (short) (len % AES_BLOCK) != 0
                || len > (short) (PHOTO_MAX - off)) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        if (block == 0) {
            photoLen = 0;
            photoWritten[0] = 0;
        }
        if (off != photoWritten[0]) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        Util.arrayCopyNonAtomic(ram, (short) 0, photo, off, len);
        photoWritten[0] = (short) (off + len);
    }

    /** Do dai that phai nam trong khoi 16 byte cuoi cung da ghi. */
    private void commitPhoto(short total) {
        short written = photoWritten[0];
        if (total <= 0 || total > written || total <= (short) (written - AES_BLOCK)) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        photoLen = total;
    }

    /** 31 READ_DATA - can PIN. P1=01: ho so 112 | P1=02 P2=so khoi: anh, toi da 240. */
    private void readData(APDU apdu) {
        requirePin();
        byte[] buf = apdu.getBuffer();
        short block = (short) (buf[ISO7816.OFFSET_P2] & 0xFF);
        switch (buf[ISO7816.OFFSET_P1]) {
            case P1_PROFILE:
                requireBlock(block, (short) 1);
                send(apdu, profile, (short) 0, PROFILE_LEN);
                break;
            case P1_PHOTO:
                requireBlock(block, blocks(photoLen));
                short off = (short) (block * BLOCK_LEN);
                short left = (short) (photoLen - off);
                send(apdu, photo, off, left < BLOCK_LEN ? left : BLOCK_LEN);
                break;
            default:
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
    }

    /** So khoi 240 byte can de chua len byte. */
    private static short blocks(short len) {
        return (short) ((short) (len + BLOCK_LEN - 1) / BLOCK_LEN);
    }

    /** Kiem truoc khi nhan voi 240, neu khong khoi 137 tro len se tran so am. */
    private static void requireBlock(short block, short count) {
        if (block >= count) {
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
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
        send(apdu, ram, (short) 0, len);
    }

    private static void send(APDU apdu, byte[] source, short off, short len) {
        apdu.setOutgoing();
        apdu.setOutgoingLength(len);
        apdu.sendBytesLong(source, off, len);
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
