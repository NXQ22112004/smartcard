
package StudentCanteenApplet;

import javacard.framework.*;

public class StudentCanteenApplet extends Applet {

    private static final byte CLA = (byte) 0x80;

    private static final byte INS_SET_INFO     = (byte) 0x01;
    private static final byte INS_GET_INFO     = (byte) 0x02;
    private static final byte INS_UPDATE_INFO  = (byte) 0x03;
    private static final byte INS_VERIFY_PIN   = (byte) 0x04;
    private static final byte INS_CHANGE_PIN   = (byte) 0x05;
    private static final byte INS_PIN_STATUS   = (byte) 0x06;
    private static final byte INS_CARD_STATUS  = (byte) 0x07;
    private static final byte INS_UNBLOCK      = (byte) 0x08;

    private static final byte MAX_TRIES = (byte) 5;
    private static final byte PIN_LENGTH = (byte) 6;

    private static final byte FIELD_COUNT = (byte) 5;

    private static final short MAX_INPUT = (short) 200;

    private OwnerPIN pin;

    // Thong tin sinh vien
    private byte[] studentID;
    private byte[] studentName;
    private byte[] phone;
    private byte[] address;
    private byte[] cardID;

    // Do dai tung truong
    private byte[] fieldLengths;

    // Trang thai khoi tao thong tin
    private boolean initialized;

    // Ma quan tri demo: ADMIN2026
    private static final byte[] ADMIN_KEY = {
        'A','D','M','I','N','2','0','2','6'
    };
    private boolean isPINBlocked() {
    return pin.getTriesRemaining() == 0;
	};

    protected StudentCanteenApplet() {

        pin = new OwnerPIN(MAX_TRIES, PIN_LENGTH);

        byte[] defaultPIN = {
            '1','2','3','4','5','6'
        };

        pin.update(
            defaultPIN,
            (short) 0,
            PIN_LENGTH
        );

        studentID = new byte[20];
        studentName = new byte[40];
        phone = new byte[15];
        address = new byte[60];
        cardID = new byte[20];

        fieldLengths = new byte[5];

        initialized = false;

        register();
    }

    public static void install(
        byte[] bArray,
        short bOffset,
        byte bLength
    ) {
        new StudentCanteenApplet();
    }

    public void process(APDU apdu) {

        if (selectingApplet()) {
            return;
        }

        byte[] buf = apdu.getBuffer();

        if (buf[ISO7816.OFFSET_CLA] != CLA) {
            ISOException.throwIt(
                ISO7816.SW_CLA_NOT_SUPPORTED
            );
        }

        switch (buf[ISO7816.OFFSET_INS]) {

            case INS_SET_INFO:
                setInfo(apdu);
                break;

            case INS_GET_INFO:
                getInfo(apdu);
                break;

            case INS_UPDATE_INFO:
                updateInfo(apdu);
                break;

            case INS_VERIFY_PIN:
                verifyPIN(apdu);
                break;

            case INS_CHANGE_PIN:
                changePIN(apdu);
                break;

            case INS_PIN_STATUS:
                getPINStatus(apdu);
                break;

            case INS_CARD_STATUS:
                getCardStatus(apdu);
                break;

            case INS_UNBLOCK:
                unblockCard(apdu);
                break;

            default:
                ISOException.throwIt(
                    ISO7816.SW_INS_NOT_SUPPORTED
                );
        }
    }

    // Doc du lieu APDU
    private short receiveData(APDU apdu) {

        byte[] buf = apdu.getBuffer();

        short len = (short)(
            buf[ISO7816.OFFSET_LC] & 0xFF
        );

        short received = apdu.setIncomingAndReceive();

        while (received < len) {

            short count = apdu.receiveBytes(
                (short)(
                    ISO7816.OFFSET_CDATA + received
                )
            );

            if (count <= 0) {
                ISOException.throwIt(
                    ISO7816.SW_WRONG_LENGTH
                );
            }

            received += count;
        }

        return len;
    }

    // Lay mang theo ma truong
    private byte[] getField(byte field) {

        switch (field) {

            case 1:
                return studentID;

            case 2:
                return studentName;

            case 3:
                return phone;

            case 4:
                return address;

            case 5:
                return cardID;

            default:
                ISOException.throwIt(
                    ISO7816.SW_INCORRECT_P1P2
                );
        }

        return null;
    }

    // Kiem tra do dai toi da
    private short getMaxLength(byte field) {

        switch (field) {

            case 1:
                return (short) 20;

            case 2:
                return (short) 40;

            case 3:
                return (short) 15;

            case 4:
                return (short) 60;

            case 5:
                return (short) 20;

            default:
                ISOException.throwIt(
                    ISO7816.SW_INCORRECT_P1P2
                );
        }

        return (short) 0;
    }

    // Khoi tao thong tin sinh vien mot lan
    // Format: ID|Name|Phone|Address|CardID
    private void setInfo(APDU apdu) {

        if (initialized) {
            ISOException.throwIt(
                ISO7816.SW_CONDITIONS_NOT_SATISFIED
            );
        }

        byte[] buf = apdu.getBuffer();

        short len = receiveData(apdu);

        short start = ISO7816.OFFSET_CDATA;
        short fieldStart = start;

        byte field = 0;

        for (short i = 0; i <= len; i++) {

            boolean separator = false;

            if (i == len) {
                separator = true;
            } else if (buf[(short)(start + i)] == '|') {
                separator = true;
            }

            if (separator) {

                short fieldLen = (short)(
                    start + i - fieldStart
                );

                field++;

                if (field > FIELD_COUNT ||
                    fieldLen == 0 ||
                    fieldLen > getMaxLength(field)) {

                    ISOException.throwIt(
                        ISO7816.SW_WRONG_DATA
                    );
                }

                byte[] destination = getField(field);

                Util.arrayCopy(
                    buf,
                    fieldStart,
                    destination,
                    (short) 0,
                    fieldLen
                );

                fieldLengths[(short)(field - 1)] =
                    (byte) fieldLen;

                fieldStart = (short)(
                    start + i + 1
                );
            }
        }

        if (field != FIELD_COUNT) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_DATA
            );
        }

        initialized = true;

        ISOException.throwIt(
            ISO7816.SW_NO_ERROR
        );
    }

    // Tra cuu thong tin
    private void getInfo(APDU apdu) {

        checkInitialized();
        checkAuthenticated();

        byte[] buf = apdu.getBuffer();

        byte field = buf[ISO7816.OFFSET_P1];

        byte[] source = getField(field);

        short len = (short)(
            fieldLengths[(short)(field - 1)] & 0xFF
        );

        Util.arrayCopy(
            source,
            (short) 0,
            buf,
            (short) 0,
            len
        );

        apdu.setOutgoingAndSend(
            (short) 0,
            len
        );
    }

    // Cap nhat thong tin
    private void updateInfo(APDU apdu) {

        checkInitialized();
        checkAuthenticated();

        byte[] buf = apdu.getBuffer();

        byte field = buf[ISO7816.OFFSET_P1];

        short len = receiveData(apdu);

        if (len == 0 || len > getMaxLength(field)) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_LENGTH
            );
        }

        byte[] destination = getField(field);

        Util.arrayCopy(
            buf,
            ISO7816.OFFSET_CDATA,
            destination,
            (short) 0,
            len
        );

        fieldLengths[(short)(field - 1)] =
            (byte) len;

        ISOException.throwIt(
            ISO7816.SW_NO_ERROR
        );
    }

    // Kiem tra PIN
    private void verifyPIN(APDU apdu) {

        byte[] buf = apdu.getBuffer();

        short len = receiveData(apdu);

        if (len != PIN_LENGTH) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_LENGTH
            );
        }

        if (isPINBlocked()) {
            ISOException.throwIt(
                (short) 0x6983
            );
        }

        boolean result = pin.check(
            buf,
            ISO7816.OFFSET_CDATA,
            (byte) len
        );

        if (!result) {

            short status = (short)(
                0x63C0 | pin.getTriesRemaining()
            );

            ISOException.throwIt(status);
        }

        ISOException.throwIt(
            ISO7816.SW_NO_ERROR
        );
    }

    // Doi PIN: 6 byte PIN cu + 6 byte PIN moi
    private void changePIN(APDU apdu) {

        byte[] buf = apdu.getBuffer();

        short len = receiveData(apdu);

        if (len != 12) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_LENGTH
            );
        }

        if (isPINBlocked()) {
            ISOException.throwIt(
                (short) 0x6983
            );
        }

        boolean result = pin.check(
            buf,
            ISO7816.OFFSET_CDATA,
            PIN_LENGTH
        );

        if (!result) {

            short status = (short)(
                0x63C0 | pin.getTriesRemaining()
            );

            ISOException.throwIt(status);
        }

        pin.update(
            buf,
            (short)(
                ISO7816.OFFSET_CDATA + PIN_LENGTH
            ),
            PIN_LENGTH
        );

        ISOException.throwIt(
            ISO7816.SW_NO_ERROR
        );
    }

    // Trang thai PIN
    private void getPINStatus(APDU apdu) {

        byte[] buf = apdu.getBuffer();

        buf[0] = pin.getTriesRemaining();

        buf[1] = pin.isValidated()
            ? (byte) 1 : (byte) 0;

        buf[2] = isPINBlocked()
            ? (byte) 1 : (byte) 0;

        apdu.setOutgoingAndSend(
            (short) 0,
            (short) 3
        );
    }

    // Trang thai the
    private void getCardStatus(APDU apdu) {

        byte[] buf = apdu.getBuffer();

        buf[0] = initialized
            ? (byte) 1 : (byte) 0;

        buf[1] = isPINBlocked()
            ? (byte) 1 : (byte) 0;

        apdu.setOutgoingAndSend(
            (short) 0,
            (short) 2
        );
    }

    // Mo khoa bang ma quan tri demo
    private void unblockCard(APDU apdu) {

        byte[] buf = apdu.getBuffer();

        short len = receiveData(apdu);

        if (len != ADMIN_KEY.length) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_LENGTH
            );
        }

        if (Util.arrayCompare(
            buf,
            ISO7816.OFFSET_CDATA,
            ADMIN_KEY,
            (short) 0,
            len
        ) != 0) {

            ISOException.throwIt(
                ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED
            );
        }

        pin.resetAndUnblock();

        ISOException.throwIt(
            ISO7816.SW_NO_ERROR
        );
    }

    private void checkInitialized() {

        if (!initialized) {
            ISOException.throwIt(
                ISO7816.SW_CONDITIONS_NOT_SATISFIED
            );
        }
    }

    private void checkAuthenticated() {

        if (!pin.isValidated()) {

            ISOException.throwIt(
                ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED
            );
        }
    }
}
