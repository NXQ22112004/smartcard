package canteen.desktop;

import canteen.api.HostFrame;
import canteen.desktop.ui.AppModel;
import canteen.desktop.ui.Views;
import java.nio.file.Path;
import java.util.Map;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * Phần mềm căn tin. Tham số tùy chọn: {@code --port=9027} nếu card-host chạy ở cổng khác,
 * {@code --data=thư-mục} để đặt thư mục dữ liệu ở chỗ khác (mặc định: the-can-tin trong thư mục người dùng).
 */
public final class DesktopApp extends Application {

    private AppModel model;

    @Override
    public void start(Stage stage) {
        Map<String, String> options = getParameters().getNamed();
        String port = options.get("port");
        String data = options.get("data");
        model = new AppModel(port == null ? HostFrame.DEFAULT_PORT : Integer.parseInt(port),
                data == null ? Path.of(System.getProperty("user.home"), "the-can-tin") : Path.of(data));
        stage.setTitle("Thẻ căn tin trường");
        stage.setScene(new Scene(Views.<Parent>load("main", model), 1180, 780));
        stage.setMinWidth(1000);
        stage.setMinHeight(560);
        // Laptop để tỉ lệ hiển thị 125–150% thì màn hình thấp hơn cửa sổ: phóng to cho vừa, đừng để khuất mép dưới
        stage.setMaximized(Screen.getPrimary().getVisualBounds().getHeight() < 830);
        stage.show();
    }

    @Override
    public void stop() {
        model.close();
    }
}
