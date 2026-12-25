package server;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Chụp màn hình, thu nhỏ nếu quá rộng và nén JPEG. */
final class ScreenCapturer {
    private ScreenCapturer() {}

    /** Chụp nguyên màn hình (chưa nén). */
    static BufferedImage capture(Robot robot, Rectangle screen) {
        return robot.createScreenCapture(screen);
    }

    /** Thu nhỏ nếu rộng quá maxWidth, (tuỳ chọn) vẽ con trỏ, rồi nén JPEG với chất lượng quality. */
    static byte[] encodeJpeg(BufferedImage img, Rectangle screen, boolean drawCursor, int maxWidth, float quality)
            throws IOException {
        if (img.getWidth() > maxWidth) {
            int w = maxWidth;
            int h = img.getHeight() * w / img.getWidth();
            BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = small.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, 0, 0, w, h, null);
            g.dispose();
            img = small;
        } else if (drawCursor) {
            BufferedImage copy = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = copy.createGraphics();
            g.drawImage(img, 0, 0, null);
            g.dispose();
            img = copy;
        }
        if (drawCursor) drawCursor(img, screen);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(128 * 1024);
            try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bytes)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(img, null, null), param);
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    /** Thu nhỏ (bilinear) nếu rộng quá maxWidth; không thì trả nguyên ảnh. */
    static BufferedImage scale(BufferedImage img, int maxWidth) {
        if (img.getWidth() <= maxWidth) return img;
        int w = maxWidth;
        int h = img.getHeight() * w / img.getWidth();
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, w, h, null);
        g.dispose();
        return small;
    }

    /** Nén JPEG một ảnh (hoặc một vùng getSubimage) với chất lượng quality. */
    static byte[] jpeg(BufferedImage img, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(64 * 1024);
            try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bytes)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(img, null, null), param);
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    /** Robot không chụp con trỏ chuột, nên vẽ lại mũi tên tại vị trí thật của chuột (client Android cần thấy). */
    private static void drawCursor(BufferedImage img, Rectangle screen) {
        java.awt.PointerInfo info = java.awt.MouseInfo.getPointerInfo();
        if (info == null) return;
        java.awt.Point p = info.getLocation();
        double scale = (double) img.getWidth() / screen.width;
        int x = (int) Math.round((p.x - screen.x) * scale);
        int y = (int) Math.round((p.y - screen.y) * scale);
        if (x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight()) return;
        double k = 1.8; // đủ to để nhìn rõ trên màn hình điện thoại
        java.awt.geom.Path2D.Double arrow = new java.awt.geom.Path2D.Double();
        arrow.moveTo(0, 0);
        arrow.lineTo(0, 16);
        arrow.lineTo(4, 12.5);
        arrow.lineTo(7, 19);
        arrow.lineTo(9.5, 18);
        arrow.lineTo(6.5, 11.5);
        arrow.lineTo(12, 11.5);
        arrow.closePath();
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(x, y);
        g.scale(k, k);
        g.setColor(java.awt.Color.WHITE);
        g.fill(arrow);
        g.setColor(java.awt.Color.BLACK);
        g.setStroke(new java.awt.BasicStroke(1f));
        g.draw(arrow);
        g.dispose();
    }
}
