package canteen;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.OwnerPIN;
import javacard.framework.Util;
import javacard.security.AESKey;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import javacard.security.KeyPair;
import javacard.security.MessageDigest;
import javacard.security.RandomData;
import javacard.security.RSAPublicKey;
import javacard.security.Signature;
import javacardx.crypto.Cipher;

/**
 * THE CAN TIN TRUONG - applet duy nhat tren the.
 *
 * Da co: vong doi the (mang 1), PIN va PUK (mang 2), ho so va anh ma hoa AES (mang 3),
 * xac thuc the bang RSA (mang 4), vi tien (mang 5). Bang lenh day du: docs/APDU.md.
 *
 * Khoa ma hoa: du lieu ma hoa bang DEK (AES-128 ngau nhien). EEPROM chi giu DEK da "boc"
 * bang khoa sinh tu PIN va bang khoa sinh tu PUK. DEK ban ro chi o trong RAM.
 *
 * Viet theo Java Card 2.2.2: chi dung byte/short, moi doi tuong tao trong constructor.
 * Chu thich khong dau de JCIDE mo khong bi loi font.
 *
 * AID goi:    F0 43 41 4E 54 45 45 4E       (F0 + "CANTEEN")
 * AID applet: F0 43 41 4E 54 45 45 4E 01
 */
public class CanteenApplet extends Applet {

    /** Phien ban bang APDU: 1.3. Doi bang lenh thi phai tang so nay. */
    static final byte PROTOCOL_VERSION = (byte) 0x13;

    /**
     * Mo lenh F1 READ_RAW de chieu "doc trom EEPROM chi thay du lieu da ma hoa".
     * Chi tra ban ma hoa, khong bao gio tra salt va khoa da boc. Nap len the that thi doi thanh false.
     */
    static final boolean DEMO = true;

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
    static final byte INS_SET_PHONE  = (byte) 0x32;
    static final byte INS_READ_RAW   = (byte) 0xF1;
    /** P1 cua WRITE_DATA va READ_DATA. */
    static final byte P1_PROFILE      = (byte) 0x01;
    static final byte P1_PHOTO        = (byte) 0x02;
    static final byte P1_PHOTO_COMMIT = (byte) 0x03;
    /** Chi READ_RAW: vi tien va lich su. */
    static final byte P1_WALLET       = (byte) 0x03;

    // ---- Mang 4: xac thuc the ----
    static final byte INS_INTERNAL_AUTH = (byte) 0x50;

    // ---- Mang 5: vi tien ----
    static final byte INS_GET_BALANCE = (byte) 0x40;
    static final byte INS_TOPUP       = (byte) 0x41;
    static final byte INS_PAY         = (byte) 0x42;
    static final byte INS_GET_HISTORY = (byte) 0x43;
    static final byte INS_SET_LIMIT   = (byte) 0x44;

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
    static final short SW_INSUFFICIENT_FUNDS   = (short) 0x9401;
    static final short SW_WALLET_FULL          = (short) 0x9402;
    static final short SW_DAILY_LIMIT          = (short) 0x9403;
    static final short SW_BAD_SCHOOL_SIGNATURE = (short) 0x9404;
    static final short SW_WRONG_COUNTER        = (short) 0x9405;

    // ---- Nhan 1 byte dau moi ban tin dem ky ----
    static final byte TAG_TERMINATE   = (byte) 'X';
    static final byte TAG_PROFILE     = (byte) 'H';
    static final byte TAG_TOPUP_ORDER = (byte) 'N';
    static final byte TAG_RAISE_LIMIT = (byte) 'L';
    static final byte TAG_CARD_AUTH   = (byte) 'A';
    static final byte TAG_PAID        = (byte) 'P';
    static final byte TAG_TOPPED_UP   = (byte) 'T';

    static final byte PIN_LEN   = (byte) 6;
    static final byte PIN_TRIES = (byte) 3;
    static final byte PUK_LEN   = (byte) 8;
    static final byte PUK_TRIES = (byte) 5;
    static final short COUNTER_MAX = (short) 32767;

    static final short CARD_ID_LEN = (short) 8;
    static final short RSA_LEN     = (short) 128;
    static final short EXP_MAX     = (short) 4;
    static final short INIT_LEN    = (short) (CARD_ID_LEN + PIN_LEN + PUK_LEN);
    static final short STATUS_LEN  = (short) 17;
    static final short RAM_LEN     = (short) 256;

    /** AES lam viec theo khoi 16 byte nen moi do dai deu la boi so 16. */
    static final short AES_BLOCK   = (short) 16;
    static final short PROFILE_LEN = (short) 112;
    static final short BLOCK_LEN   = (short) 240;
    static final short PHOTO_MAX   = (short) 8192;
    static final short PHONE_LEN   = (short) 10;
    /** Vi tri so dien thoai trong ho so. */
    static final short PHONE_OFF   = (short) 90;
    static final short CHALLENGE_LEN = (short) 16;

    // ---- Vi tien: moi so tien tinh bang nghin dong ----
    static final short WALLET_MAX    = (short) 5000;
    static final short LIMIT_DEFAULT = (short) 100;
    static final short NONCE_LEN     = (short) 8;
    /** So giao dich gan nhat the giu lai; moi ban ghi vua mot khoi AES. */
    static final short HISTORY_SIZE  = (short) 10;

    // ---- Vung lam viec trong ram[]: byte 0..239 la du lieu, 240..255 la IV ----
    static final short IV_OFF    = (short) 240;
    /** Dung luc tinh khoa: byte 0..31 la PIN/PUK dang xu ly, khong duoc de len nhau. */
    static final short HASH_OFF  = (short) 32;
    static final short DEK_OFF   = (short) 64;
    static final short WRAP_OFF  = (short) 80;
    static final short SALT_OFF  = (short) 96;
    /**
     * Dung cho lenh vi tien: 0..141 du lieu lenh | 144 vi ban ro 16 | 160 ban ghi lich su 16 |
     * 176 ban tin dem ky. Vi: so du 2 | da chi hom nay 2 | han muc ngay 2 | ngay gan nhat 2 | 0 x 8.
     */
    static final short WALLET_OFF = (short) 144;
    static final short W_BALANCE  = WALLET_OFF;
    static final short W_SPENT    = (short) (WALLET_OFF + 2);
    static final short W_LIMIT    = (short) (WALLET_OFF + 4);
    static final short W_DAY      = (short) (WALLET_OFF + 6);
    static final short RECORD_OFF = (short) 160;
    static final short MSG_OFF    = (short) 176;

    // ---- Luu ben (EEPROM): con nguyen khi rut the ----
    private byte storedState;
    private byte steps;
    private short counter;
    private short photoLen;
    private final byte[] cardId;
    /** IV 16 | ho so da ma hoa 112. */
    private final byte[] profile;
    /** Anh da ma hoa; IV cua moi khoi suy ra tu photoIv. */
    private final byte[] photo;
    private final byte[] photoIv;
    /** DEK boc bang khoa sinh tu PIN, va mot ban nua boc bang khoa sinh tu PUK. */
    private final byte[] pinSalt;
    private final byte[] pinWrap;
    private final byte[] pukSalt;
    private final byte[] pukWrap;
    /** IV 16 | vi da ma hoa 16. */
    private final byte[] wallet;
    /** Vong 10 ban ghi da ma hoa. Moi ban ghi co counter rieng nen khong bao gio trung nhau. */
    private final byte[] history;
    /** Tong so giao dich vi; ban ghi ke tiep nam o vi tri txCount % 10. */
    private short txCount;
    private final OwnerPIN pin;
    private final OwnerPIN puk;
    private final KeyPair cardKeys;
    private final RSAPublicKey schoolKey;
    private final Signature rsa;
    private final MessageDigest sha;
    private final RandomData random;
    private final Cipher aes;

    // ---- Tam (RAM): mat khi rut the hoac chon applet khac ----
    private final byte[] ram;
    /** [0]: so byte anh da ghi lien mach tu khoi 0. */
    private final short[] photoWritten;
    /** Khoa sinh tu PIN/PUK, chi dung de boc va mo DEK. */
    private final AESKey kek;
    /** Khoa ma hoa du lieu, ban ro. */
    private final AESKey dek;
    /**
     * [0]: dek dang dung duoc. Khong dung dek.isInitialized(): co trinh gia lap van bao true
     * sau khi mat dien, luc do khoa toan so 0.
     */
    private final boolean[] dekReady;

    private CanteenApplet() {
        storedState = STATE_BLANK;
        cardId = new byte[CARD_ID_LEN];
        profile = new byte[(short) (AES_BLOCK + PROFILE_LEN)];
        photo = new byte[PHOTO_MAX];
        photoIv = new byte[AES_BLOCK];
        pinSalt = new byte[AES_BLOCK];
        pinWrap = new byte[AES_BLOCK];
        pukSalt = new byte[AES_BLOCK];
        pukWrap = new byte[AES_BLOCK];
        wallet = new byte[(short) (AES_BLOCK + AES_BLOCK)];
        history = new byte[(short) (HISTORY_SIZE * AES_BLOCK)];
        pin = new OwnerPIN(PIN_TRIES, PIN_LEN);
        puk = new OwnerPIN(PUK_TRIES, PUK_LEN);
        cardKeys = newCardKeys();
        schoolKey = (RSAPublicKey) KeyBuilder.buildKey(
                KeyBuilder.TYPE_RSA_PUBLIC, KeyBuilder.LENGTH_RSA_1024, false);
        rsa = Signature.getInstance(Signature.ALG_RSA_SHA_PKCS1, false);
        sha = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        random = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
        aes = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
        ram = JCSystem.makeTransientByteArray(RAM_LEN, JCSystem.CLEAR_ON_DESELECT);
        photoWritten = JCSystem.makeTransientShortArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        dekReady = JCSystem.makeTransientBooleanArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        kek = (AESKey) KeyBuilder.buildKey(
                KeyBuilder.TYPE_AES_TRANSIENT_DESELECT, KeyBuilder.LENGTH_AES_128, false);
        dek = (AESKey) KeyBuilder.buildKey(
                KeyBuilder.TYPE_AES_TRANSIENT_DESELECT, KeyBuilder.LENGTH_AES_128, false);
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
        closeSession();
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
            case INS_SET_PHONE:      setPhone(apdu);     break;
            case INS_READ_RAW:       readRaw(apdu);      break;
            case INS_INTERNAL_AUTH:  internalAuth(apdu); break;
            case INS_GET_BALANCE:    getBalance(apdu);   break;
            case INS_TOPUP:          topUp(apdu);        break;
            case INS_PAY:            pay(apdu);          break;
            case INS_GET_HISTORY:    getHistory(apdu);   break;
            case INS_SET_LIMIT:      setLimit(apdu);     break;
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
        if (!pin.isValidated() || !dekReady[0]) {
            ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        }
    }

    /** Dong phien PIN: quen PIN da nhap va xoa DEK khoi RAM. */
    private void closeSession() {
        pin.reset();
        dekReady[0] = false;
        dek.clearKey();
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
     * 11 ISSUE_INIT - cardId 8 | PIN 6 | PUK 8. Sinh cap khoa RSA va DEK ngay tren the.
     * DEK o trong RAM den khi ghi xong ho so; mat dien giua chung thi goi lai lenh nay.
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

        random.generateData(ram, DEK_OFF, AES_BLOCK);
        wrapDek(CARD_ID_LEN, PIN_LEN, pinSalt, pinWrap);
        wrapDek((short) (CARD_ID_LEN + PIN_LEN), PUK_LEN, pukSalt, pukWrap);
        dek.setKey(ram, DEK_OFF);
        dekReady[0] = true;
        wipe();

        // Vi trong, han muc mac dinh
        txCount = 0;
        Util.setShort(ram, W_LIMIT, LIMIT_DEFAULT);
        sealWallet();
        saveWallet();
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
        closeSession();   // DEK luc phat hanh khong duoc song sang phien cua chu the
    }

    /** F0 TERMINATE - chu ky truong 128 tren 'X' | cardId 8 | counter 2. Khong the quay lai. */
    private void terminate(APDU apdu) {
        if (storedState != STATE_ACTIVE) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), RSA_LEN);
        short off = putHeader(TAG_TERMINATE, RSA_LEN);
        off = Util.setShort(ram, off, counter);
        requireSchoolSignature(RSA_LEN, (short) (off - RSA_LEN), (short) 0);
        storedState = STATE_TERMINATED;
    }

    // =================================================================
    //  PIN VA PUK
    // =================================================================

    /** 20 VERIFY_PIN - PIN 6. Dung thi mo DEK vao RAM, dung den khi rut the hoac LOGOUT. */
    private void verifyPin(APDU apdu) {
        requireActive();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), PIN_LEN);
        requireDigits((short) 0, PIN_LEN);
        closeSession();
        boolean ok = pin.check(ram, (short) 0, PIN_LEN);
        if (ok) {
            unwrapDek((short) 0, PIN_LEN, pinSalt, pinWrap);
            dek.setKey(ram, DEK_OFF);
            dekReady[0] = true;
        }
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
        replacePin(pin, PIN_LEN, pinSalt, pinWrap);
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
        replacePin(puk, PUK_LEN, pukSalt, pukWrap);
    }

    /**
     * ram = ma dang giu | PIN moi. Dung ma thi mo DEK bang ma do, boc lai bang PIN moi.
     * Ho so va anh khong phai ma hoa lai vi DEK khong doi.
     * PIN, salt va ban boc phai doi cung luc: lech nhau la mat het du lieu.
     */
    private void replacePin(OwnerPIN secret, byte secretLen, byte[] salt, byte[] wrap) {
        requireDigits((short) 0, (short) (secretLen + PIN_LEN));
        closeSession();
        boolean ok = secret.check(ram, (short) 0, secretLen);
        if (ok) {
            unwrapDek((short) 0, secretLen, salt, wrap);
            JCSystem.beginTransaction();
            wrapDek(secretLen, PIN_LEN, pinSalt, pinWrap);
            pin.update(ram, secretLen, PIN_LEN);   // dat lai so luot thu, dong phien PIN
            JCSystem.commitTransaction();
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
        closeSession();
    }

    private static void throwWrong(OwnerPIN secret) {
        ISOException.throwIt((short) (SW_WRONG_PIN | secret.getTriesRemaining()));
    }

    // =================================================================
    //  KHOA SINH TU PIN / PUK
    // =================================================================

    /** kek = 16 byte dau cua SHA-256(salt | ma), ma nam o ram[off..]. */
    private void deriveKek(byte[] salt, short saltOff, short off, short len) {
        sha.reset();
        sha.update(salt, saltOff, AES_BLOCK);
        sha.doFinal(ram, off, len, ram, HASH_OFF);
        kek.setKey(ram, HASH_OFF);
    }

    /** Boc DEK dang o ram[DEK_OFF..] bang ma o ram[off..], salt moi moi lan. Tinh trong RAM roi moi ghi. */
    private void wrapDek(short off, short len, byte[] salt, byte[] wrap) {
        random.generateData(ram, SALT_OFF, AES_BLOCK);
        deriveKek(ram, SALT_OFF, off, len);
        aes.init(kek, Cipher.MODE_ENCRYPT);   // khong dua IV thi IV = 0; dung mot khoi nen ra y het ECB
        aes.doFinal(ram, DEK_OFF, AES_BLOCK, ram, WRAP_OFF);
        kek.clearKey();
        Util.arrayCopy(ram, SALT_OFF, salt, (short) 0, AES_BLOCK);
        Util.arrayCopy(ram, WRAP_OFF, wrap, (short) 0, AES_BLOCK);
    }

    /** Mo DEK ra ram[DEK_OFF..]. Goi xong phai wipe(). */
    private void unwrapDek(short off, short len, byte[] salt, byte[] wrap) {
        deriveKek(salt, (short) 0, off, len);
        aes.init(kek, Cipher.MODE_DECRYPT);
        aes.doFinal(wrap, (short) 0, AES_BLOCK, ram, DEK_OFF);
        kek.clearKey();
    }

    private void requireDek() {
        if (!dekReady[0]) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    // =================================================================
    //  HO SO VA ANH
    // =================================================================

    /**
     * 30 WRITE_DATA
     * P1=01 ho so: the trang gui 112 byte; the hoat dong phai co PIN va gui kem chu ky truong 128.
     * P1=02 P2=so khoi: anh, toi da 240, chia het cho 16. P1=03 tong do dai anh 2: chot anh.
     * Anh chi ghi luc phat hanh.
     */
    private void writeData(APDU apdu) {
        byte[] buf = apdu.getBuffer();
        byte what = buf[ISO7816.OFFSET_P1];
        short block = (short) (buf[ISO7816.OFFSET_P2] & 0xFF);
        if (what == P1_PROFILE && storedState != STATE_BLANK) {
            requireBlock(block, (short) 1);
            updateProfile(apdu);
            return;
        }
        requireBlank();
        requireStep(STEP_INIT);
        requireDek();
        switch (what) {
            case P1_PROFILE:
                requireBlock(block, (short) 1);
                requireLength(receive(apdu), PROFILE_LEN);
                steps &= (byte) ~STEP_PROFILE;
                storeProfile();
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
     * Ho so moi 112 | chu ky truong 128 tren 'H' | cardId 8 | counter 2 | ho so moi.
     * Xong thi tang counter: chu ky cu khong gui lai duoc de quay ve ho so truoc.
     */
    private void updateProfile(APDU apdu) {
        requirePin();
        requireLength(receive(apdu), (short) (PROFILE_LEN + RSA_LEN));
        requireCounterLeft();
        // ram da chat 240 byte nen phan dau cua ban tin nam o cuoi, dua vao chu ky truoc bang update()
        short end = putHeader(TAG_PROFILE, IV_OFF);
        end = Util.setShort(ram, end, counter);
        rsa.init(schoolKey, Signature.MODE_VERIFY);
        rsa.update(ram, IV_OFF, (short) (end - IV_OFF));
        if (!rsa.verify(ram, (short) 0, PROFILE_LEN, ram, PROFILE_LEN, RSA_LEN)) {
            ISOException.throwIt(SW_BAD_SCHOOL_SIGNATURE);
        }
        JCSystem.beginTransaction();
        storeProfile();
        counter++;
        JCSystem.commitTransaction();
    }

    /** 32 SET_PHONE - can PIN. SDT 10 chu so: chu the tu sua duoc, khong can chu ky truong. */
    private void setPhone(APDU apdu) {
        requirePin();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), PHONE_LEN);
        requireDigits((short) 0, PHONE_LEN);
        Util.arrayCopyNonAtomic(ram, (short) 0, ram, PROFILE_LEN, PHONE_LEN);
        loadProfile();
        Util.arrayCopyNonAtomic(ram, PROFILE_LEN, ram, PHONE_OFF, PHONE_LEN);
        JCSystem.beginTransaction();
        storeProfile();
        JCSystem.commitTransaction();
        wipe();
    }

    /** Ma hoa ram[0..112) voi IV moi roi ghi xuong EEPROM. Ma hoa trong RAM, khong de Cipher ghi thang EEPROM. */
    private void storeProfile() {
        random.generateData(ram, IV_OFF, AES_BLOCK);
        aes.init(dek, Cipher.MODE_ENCRYPT, ram, IV_OFF, AES_BLOCK);
        aes.doFinal(ram, (short) 0, PROFILE_LEN, ram, (short) 0);
        Util.arrayCopy(ram, IV_OFF, profile, (short) 0, AES_BLOCK);
        Util.arrayCopy(ram, (short) 0, profile, AES_BLOCK, PROFILE_LEN);
    }

    /** Giai ma ho so ra ram[0..112). */
    private void loadProfile() {
        aes.init(dek, Cipher.MODE_DECRYPT, profile, (short) 0, AES_BLOCK);
        aes.doFinal(profile, AES_BLOCK, PROFILE_LEN, ram, (short) 0);
    }

    /** IV cua tung khoi anh = photoIv voi byte cuoi XOR so khoi: khoi nao cung co IV rieng. */
    private void initPhotoCipher(short block, byte mode) {
        Util.arrayCopyNonAtomic(photoIv, (short) 0, ram, IV_OFF, AES_BLOCK);
        ram[(short) (IV_OFF + AES_BLOCK - 1)] ^= (byte) block;
        aes.init(dek, mode, ram, IV_OFF, AES_BLOCK);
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
            random.generateData(ram, IV_OFF, AES_BLOCK);
            Util.arrayCopy(ram, IV_OFF, photoIv, (short) 0, AES_BLOCK);
        }
        if (off != photoWritten[0]) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        initPhotoCipher(block, Cipher.MODE_ENCRYPT);
        aes.doFinal(ram, (short) 0, len, ram, (short) 0);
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
                loadProfile();
                send(apdu, PROFILE_LEN);
                break;
            case P1_PHOTO:
                requireBlock(block, blocks(photoLen));
                short off = (short) (block * BLOCK_LEN);
                short len = photoBlockLen(off);
                initPhotoCipher(block, Cipher.MODE_DECRYPT);
                aes.doFinal(photo, off, padded(len), ram, (short) 0);
                send(apdu, len);
                break;
            default:
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
        wipe();
    }

    /** F1 READ_RAW - chi de demo, khong can PIN: tra dung nhung byte dang nam trong EEPROM. */
    private void readRaw(APDU apdu) {
        if (!DEMO) {
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
        requireActive();
        byte[] buf = apdu.getBuffer();
        short block = (short) (buf[ISO7816.OFFSET_P2] & 0xFF);
        switch (buf[ISO7816.OFFSET_P1]) {
            case P1_PROFILE:
                requireBlock(block, (short) 1);
                send(apdu, profile, (short) 0, (short) profile.length);
                break;
            case P1_PHOTO:
                requireBlock(block, blocks(photoLen));
                short off = (short) (block * BLOCK_LEN);
                send(apdu, photo, off, padded(photoBlockLen(off)));
                break;
            case P1_WALLET:
                requireBlock(block, (short) 1);
                Util.arrayCopyNonAtomic(history, (short) 0, ram, Util.arrayCopyNonAtomic(
                        wallet, (short) 0, ram, (short) 0, (short) wallet.length), (short) history.length);
                send(apdu, (short) (wallet.length + history.length));
                break;
            default:
                ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
    }

    private short photoBlockLen(short off) {
        short left = (short) (photoLen - off);
        return left < BLOCK_LEN ? left : BLOCK_LEN;
    }

    private static short padded(short len) {
        return (short) ((short) (len + AES_BLOCK - 1) / AES_BLOCK * AES_BLOCK);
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
    //  XAC THUC THE
    // =================================================================

    /**
     * 50 INTERNAL_AUTH - so ngau nhien 16. The ky 'A' | cardId 8 | so ngau nhien bang khoa rieng,
     * tra ve chu ky 128. Khong can PIN: phan mem hoi moi khi cam the, ke ca the dang khoa PIN.
     */
    private void internalAuth(APDU apdu) {
        if (currentState() != STATE_PIN_BLOCKED) {
            requireActive();
        }
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), CHALLENGE_LEN);
        Util.arrayCopyNonAtomic(ram, (short) 0, ram, RSA_LEN, CHALLENGE_LEN);
        short off = putHeader(TAG_CARD_AUTH, (short) 0);
        off = Util.arrayCopyNonAtomic(ram, RSA_LEN, ram, off, CHALLENGE_LEN);
        rsa.init(cardKeys.getPrivate(), Signature.MODE_SIGN);
        short len = rsa.sign(ram, (short) 0, off, ram, off);
        send(apdu, ram, off, len);
    }

    // =================================================================
    //  VI TIEN
    // =================================================================

    /** 40 GET_BALANCE - can PIN. So du 2 | da chi 2 | han muc 2 | ngay gan nhat 2 | counter 2. */
    private void getBalance(APDU apdu) {
        requirePin();
        requireP1P2Zero(apdu);
        openWallet();
        short end = Util.setShort(ram, (short) (W_DAY + 2), counter);
        send(apdu, ram, WALLET_OFF, (short) (end - WALLET_OFF));
        wipe();
    }

    /**
     * 41 TOPUP - can PIN. Tien 2 | ngay 2 | counter 2 | nonce 8 | chu ky truong 128 tren
     * 'N' | cardId 8 | tien 2 | ngay 2 | counter 2. Chi co PIN thi khong tu nap tien duoc.
     */
    private void topUp(APDU apdu) {
        requirePin();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), (short) (6 + NONCE_LEN + RSA_LEN));
        short amount = requireAmountAndDay();
        short end = putHeader(TAG_TOPUP_ORDER, MSG_OFF);
        end = Util.arrayCopyNonAtomic(ram, (short) 0, ram, end, (short) 6);
        requireSchoolSignature(MSG_OFF, (short) (end - MSG_OFF), (short) (6 + NONCE_LEN));
        if (Util.getShort(ram, (short) 4) != counter) {
            ISOException.throwIt(SW_WRONG_COUNTER);   // lenh that nhung cu: bi ghi lai roi phat lai
        }
        openWallet();
        short balance = Util.getShort(ram, W_BALANCE);
        if (amount > (short) (WALLET_MAX - balance)) {
            refuse(SW_WALLET_FULL);
        }
        Util.setShort(ram, W_BALANCE, (short) (balance + amount));
        finish(apdu, TAG_TOPPED_UP, (short) 6);
    }

    /** 42 PAY - can PIN. Tien 2 | ngay 2 | nonce 8. The tu kiem so du va han muc ngay. */
    private void pay(APDU apdu) {
        requirePin();
        requireP1P2Zero(apdu);
        requireLength(receive(apdu), (short) (4 + NONCE_LEN));
        short amount = requireAmountAndDay();
        openWallet();
        short day = Util.getShort(ram, (short) 2);
        if (day > Util.getShort(ram, W_DAY)) {   // sang ngay moi; ngay lui lai thi khong duoc tinh lai tu dau
            Util.setShort(ram, W_DAY, day);
            Util.setShort(ram, W_SPENT, (short) 0);
        }
        short balance = Util.getShort(ram, W_BALANCE);
        if (amount > balance) {
            refuse(SW_INSUFFICIENT_FUNDS);
        }
        short spent = Util.getShort(ram, W_SPENT);
        if (amount > (short) (Util.getShort(ram, W_LIMIT) - spent)) {
            refuse(SW_DAILY_LIMIT);
        }
        Util.setShort(ram, W_BALANCE, (short) (balance - amount));
        Util.setShort(ram, W_SPENT, (short) (spent + amount));
        finish(apdu, TAG_PAID, (short) 4);
    }

    /**
     * Doan cuoi chung cua TOPUP va PAY. Vao: ram[0..4) = tien | ngay, vi moi (ban ro) o WALLET_OFF.
     * Ky bien nhan TRUOC khi ghi: ky lau nhat, lam truoc thi khoang "da tru tien ma chua kip tra loi"
     * chi con vai mili giay. Vi, lich su va counter ghi chung mot giao dich: doi het hoac khong doi gi.
     * Tra ve: so du 2 | counter 2 | chu ky the 128.
     */
    private void finish(APDU apdu, byte tag, short nonceOff) {
        requireCounterLeft();
        // Bien nhan: nhan | cardId 8 | tien 2 | so du moi 2 | counter moi 2 | ngay 2 | nonce 8
        short body = putHeader(tag, MSG_OFF);
        short end = Util.arrayCopyNonAtomic(ram, (short) 0, ram, body, (short) 2);
        end = Util.arrayCopyNonAtomic(ram, W_BALANCE, ram, end, (short) 2);
        end = Util.setShort(ram, end, (short) (counter + 1));
        end = Util.arrayCopyNonAtomic(ram, (short) 2, ram, end, (short) 2);
        // Ban ghi lich su: nhan | tien 2 | so du 2 | counter 2 | ngay 2 | 0 x 7
        Util.arrayFillNonAtomic(ram, RECORD_OFF, AES_BLOCK, (byte) 0);
        ram[RECORD_OFF] = tag;
        Util.arrayCopyNonAtomic(ram, body, ram, (short) (RECORD_OFF + 1), (short) (end - body));
        end = Util.arrayCopyNonAtomic(ram, nonceOff, ram, end, NONCE_LEN);

        Util.arrayCopyNonAtomic(ram, (short) (body + 2), ram, (short) 0, (short) 4);
        rsa.init(cardKeys.getPrivate(), Signature.MODE_SIGN);
        short len = rsa.sign(ram, MSG_OFF, (short) (end - MSG_OFF), ram, (short) 4);

        sealWallet();
        aes.init(dek, Cipher.MODE_ENCRYPT);
        aes.doFinal(ram, RECORD_OFF, AES_BLOCK, ram, RECORD_OFF);
        JCSystem.beginTransaction();
        saveWallet();
        Util.arrayCopy(ram, RECORD_OFF, history, (short) (txCount % HISTORY_SIZE * AES_BLOCK), AES_BLOCK);
        txCount++;
        counter++;
        JCSystem.commitTransaction();

        closeSession();   // giao dich nao cung phai nhap lai PIN
        send(apdu, (short) (4 + len));
        wipe();
    }

    /** 43 GET_HISTORY - can PIN. Toi da 10 ban ghi 16 byte, moi nhat dung truoc. */
    private void getHistory(APDU apdu) {
        requirePin();
        requireP1P2Zero(apdu);
        short count = txCount < HISTORY_SIZE ? txCount : HISTORY_SIZE;
        short from = txCount;
        short end = 0;
        while (count-- > 0) {
            from--;
            aes.init(dek, Cipher.MODE_DECRYPT);
            end += aes.doFinal(history, (short) (from % HISTORY_SIZE * AES_BLOCK), AES_BLOCK, ram, end);
        }
        if (end > 0) {
            send(apdu, end);
        }
        wipe();
    }

    /**
     * 44 SET_LIMIT - can PIN. Ha: han muc 2. Nang: han muc 2 | chu ky truong 128 tren
     * 'L' | cardId 8 | han muc 2 | counter 2; xong thi tang counter va tinh lai so da chi tu 0,
     * nho vay cuu duoc the bi mot may sai dong ho ghi ngay o tuong lai.
     */
    private void setLimit(APDU apdu) {
        requirePin();
        requireP1P2Zero(apdu);
        short len = receive(apdu);
        boolean signed = len == (short) (2 + RSA_LEN);
        if (!signed) {
            requireLength(len, (short) 2);
        }
        short limit = Util.getShort(ram, (short) 0);
        if (limit < 0 || limit > WALLET_MAX) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        if (signed) {
            requireCounterLeft();
            short end = Util.setShort(ram, putHeader(TAG_RAISE_LIMIT, MSG_OFF), limit);
            end = Util.setShort(ram, end, counter);
            requireSchoolSignature(MSG_OFF, (short) (end - MSG_OFF), (short) 2);
        }
        openWallet();
        if (signed) {
            Util.setShort(ram, W_SPENT, (short) 0);
            Util.setShort(ram, W_DAY, (short) 0);
        } else if (limit > Util.getShort(ram, W_LIMIT)) {
            refuse(SW_BAD_SCHOOL_SIGNATURE);
        }
        Util.setShort(ram, W_LIMIT, limit);
        sealWallet();
        JCSystem.beginTransaction();
        saveWallet();
        if (signed) {
            counter++;
        }
        JCSystem.commitTransaction();
        wipe();
    }

    /** Tu choi khi vi dang o ban ro trong RAM: xoa truoc roi moi bao loi. Phien PIN van mo. */
    private void refuse(short sw) {
        wipe();
        ISOException.throwIt(sw);
    }

    /** Tien o ram[0..2) phai tu 1 den 5000, ngay o ram[2..4) khong am. Tra ve so tien. */
    private short requireAmountAndDay() {
        short amount = Util.getShort(ram, (short) 0);
        if (amount <= 0 || amount > WALLET_MAX || ram[2] < 0) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        return amount;
    }

    private void requireCounterLeft() {
        if (counter == COUNTER_MAX) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    /** Giai ma vi ra ram[WALLET_OFF..]. */
    private void openWallet() {
        aes.init(dek, Cipher.MODE_DECRYPT, wallet, (short) 0, AES_BLOCK);
        aes.doFinal(wallet, AES_BLOCK, AES_BLOCK, ram, WALLET_OFF);
    }

    /** Ma hoa vi trong RAM voi IV moi. Goi truoc beginTransaction, roi saveWallet() moi ghi EEPROM. */
    private void sealWallet() {
        random.generateData(ram, IV_OFF, AES_BLOCK);
        aes.init(dek, Cipher.MODE_ENCRYPT, ram, IV_OFF, AES_BLOCK);
        aes.doFinal(ram, WALLET_OFF, AES_BLOCK, ram, WALLET_OFF);
    }

    private void saveWallet() {
        Util.arrayCopy(ram, IV_OFF, wallet, (short) 0, AES_BLOCK);
        Util.arrayCopy(ram, WALLET_OFF, wallet, AES_BLOCK, AES_BLOCK);
    }

    // =================================================================
    //  TIEN ICH DUNG CHUNG (cac mang sau dung lai)
    // =================================================================

    /** Phan dau chung cua moi ban tin dem ky: nhan 1 | cardId 8. Tra ve vi tri ke tiep. */
    private short putHeader(byte tag, short off) {
        ram[off++] = tag;
        return Util.arrayCopyNonAtomic(cardId, (short) 0, ram, off, CARD_ID_LEN);
    }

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
