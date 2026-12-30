package canteen.desktop.service;

import canteen.api.Commands;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/** Đưa ảnh bất kỳ về JPEG 120×160, tối đa 8192 byte để ghi vừa thẻ. */
public final class PhotoCodec {

    public static final int WIDTH = 120;
    public static final int HEIGHT = 160;

    private PhotoCodec() { }

    /** Đọc file và thu bớt ảnh quá lớn để các bước sau chạy nhanh. */
    public static BufferedImage read(File file) {
        BufferedImage image;
        try {
            image = ImageIO.read(file);
        } catch (IOException | RuntimeException e) {   // file hỏng có thể ném cả hai loại
            image = null;
        }
        if (image == null) {
            throw new IllegalArgumentException("Không đọc được ảnh này, hãy chọn file JPG hoặc PNG khác");
        }
        // Thu nhỏ từng nửa một: thu một phát từ ảnh 12 MP xuống 120 điểm sẽ bị răng cưa
        while (image.getWidth() >= 4 * HEIGHT && image.getHeight() >= 4 * HEIGHT) {
            int w = image.getWidth() / 2;
            int h = image.getHeight() / 2;
            image = draw(image, w, h, w, h);
        }
        return image;
    }

    /** Xoay phải 90 độ: ảnh chụp bằng điện thoại hay bị nằm ngang. */
    public static BufferedImage rotate(BufferedImage source) {
        BufferedImage out = new BufferedImage(source.getHeight(), source.getWidth(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.translate(out.getWidth(), 0);
        g.rotate(Math.PI / 2);
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return out;
    }

    /** Cắt giữa theo tỉ lệ 3:4, thu nhỏ, giảm dần chất lượng cho tới khi vừa thẻ. */
    public static byte[] toCardJpeg(BufferedImage source) {
        BufferedImage small = fit(source);
        for (float quality = 0.9f; quality > 0.05f; quality -= 0.1f) {
            byte[] jpeg = encode(small, quality);
            if (jpeg.length <= Commands.PHOTO_MAX) {
                return jpeg;
            }
        }
        throw new IllegalArgumentException("Không nén được ảnh xuống " + Commands.PHOTO_MAX + " byte");
    }

    private static BufferedImage fit(BufferedImage source) {
        double scale = Math.max((double) WIDTH / source.getWidth(), (double) HEIGHT / source.getHeight());
        return draw(source, WIDTH, HEIGHT, (int) Math.round(source.getWidth() * scale),
                (int) Math.round(source.getHeight() * scale));
    }

    /** Vẽ ảnh cỡ w×h vào chính giữa khung, phần thừa bị cắt, nền trong suốt thành trắng. */
    private static BufferedImage draw(BufferedImage source, int frameW, int frameH, int w, int h) {
        BufferedImage out = new BufferedImage(frameW, frameH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, frameW, frameH);
        g.drawImage(source, (frameW - w) / 2, (frameH - h) / 2, w, h, null);
        g.dispose();
        return out;
    }

    private static byte[] encode(BufferedImage image, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("Không nén được ảnh", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
