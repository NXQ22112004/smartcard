package canteen.desktop.ui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

/** Nạp màn hình từ file FXML cùng thư mục và trao {@link AppModel} cho controller. */
public final class Views {

    /** Màn hình có việc phải làm lúc mở ra và lúc rời đi, ví dụ xóa PIN đang gõ dở. */
    public interface Screen {
        void shown();

        void hidden();
    }

    private Views() { }

    /** Controller tìm được qua {@link Node#getUserData()} của nút gốc; màn dựng tĩnh thì không có. */
    public static <T extends Node> T load(String name, AppModel model) {
        URL url = Views.class.getResource(name + ".fxml");
        if (url == null) {
            throw new IllegalArgumentException("Không có màn hình " + name);
        }
        FXMLLoader loader = new FXMLLoader(url);
        loader.setControllerFactory(type -> {
            try {
                return type.getDeclaredConstructor(AppModel.class).newInstance(model);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Controller " + type.getName() + " cần hàm tạo nhận AppModel", e);
            }
        });
        try {
            T root = loader.load();
            root.setUserData(loader.getController());
            return root;
        } catch (IOException e) {
            throw new UncheckedIOException("File " + name + ".fxml bị lỗi", e);
        }
    }

    /** Nhớ các màn đã nạp để quay lại không mất dữ liệu đang gõ. */
    static final class Cache {
        private final Map<String, Node> loaded = new HashMap<>();
        private final AppModel model;

        Cache(AppModel model) {
            this.model = model;
        }

        Node get(String name) {
            return loaded.computeIfAbsent(name, n -> load(n, model));
        }
    }
}
