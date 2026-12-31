package canteen.desktop.service;

import java.util.Locale;

/** Đổi giữa nghìn đồng (trên thẻ, trong CSDL) và chữ hiện trên màn hình. */
public final class Money {

    private Money() { }

    /** 25 thành "25.000 đ", 0 thành "0 đ". */
    public static String text(int thousands) {
        return String.format(Locale.GERMANY, "%,d đ", thousands * 1000L);
    }

    /** Đọc số tiền người dùng gõ bằng đồng: "200000", "200.000", "200 000 đ" đều thành 200. */
    public static int parse(String typed) {
        String digits = typed.replaceAll("[ .,đĐ]", "");
        if (!digits.matches("\\d{1,9}")) {
            throw new IllegalArgumentException("Số tiền không hợp lệ: " + typed);
        }
        int dong = Integer.parseInt(digits);
        if (dong % 1000 != 0) {
            throw new IllegalArgumentException("Số tiền phải chẵn nghìn đồng");
        }
        return dong / 1000;
    }
}
