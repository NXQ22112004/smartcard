package canteen.desktop;

import javafx.application.Application;

/** Lớp chạy riêng, không kế thừa Application: nhờ vậy JavaFX nạp được từ classpath thường. */
public final class Launcher {

    private Launcher() { }

    public static void main(String[] args) {
        Application.launch(DesktopApp.class, args);
    }
}
