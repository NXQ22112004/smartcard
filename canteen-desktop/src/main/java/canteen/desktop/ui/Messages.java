package canteen.desktop.ui;

import canteen.api.CardOpException;
import canteen.desktop.data.DataException;

/** Đổi lỗi kỹ thuật thành câu cho người dùng. */
final class Messages {

    private Messages() { }

    static String of(Exception error) {
        if (error instanceof IllegalArgumentException || error instanceof DataException) {
            return error.getMessage();
        }
        if (!(error instanceof CardOpException e)) {
            error.printStackTrace();
            return "Lỗi trong phần mềm: " + error;
        }
        String code = e.sw() < 0 ? "" : String.format(" (thẻ trả %04X)", e.sw());
        return switch (e.kind()) {
            case WRONG_PIN -> (e.triesLeft() == 0 ? "Sai mã và đã hết lượt thử" : "Sai mã, còn " + e.triesLeft()
                    + " lần thử") + code;
            case BLOCKED -> "Thẻ đang bị khóa PIN. Mở ở màn “Mở khóa bằng PUK”" + code;
            case PIN_REQUIRED -> "Thẻ từ chối vì chưa nhập PIN" + code;
            default -> e.getMessage();
        };
    }

    static boolean closesPinSession(Exception error) {
        return error instanceof CardOpException e && switch (e.kind()) {
            case WRONG_PIN, BLOCKED, PIN_REQUIRED, DISCONNECTED, NOT_TRUSTED -> true;
            default -> false;
        };
    }
}
