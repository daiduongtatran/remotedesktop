package server;

import common.Protocol;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * So sánh ảnh mới với ảnh đã gửi lần trước theo từng ô {@value #TILE}x{@value #TILE} điểm ảnh,
 * chỉ nén và gửi các ô thay đổi (desktop phần lớn đứng yên nên nhẹ hơn nhiều so với gửi cả khung).
 * Mỗi client một đối tượng, chỉ dùng từ một luồng.
 */
final class DeltaEncoder {
    static final int TILE = 64;
    private static final long KEYFRAME_EVERY_MS = 10_000;  // định kỳ gửi lại cả khung để đồng bộ
    private static final double FULL_IF_CHANGED = 0.4;     // đổi quá 40% số ô thì gửi cả khung cho rẻ

    /** Kết quả: đúng một trong {full, tiles}; cả hai null = ảnh không đổi. */
    static final class Result {
        final byte[] full;
        final List<Protocol.Tile> tiles;
        Result(byte[] full, List<Protocol.Tile> tiles) { this.full = full; this.tiles = tiles; }
    }

    private int[] prev;
    private int pw, ph;
    private float prevQuality;
    private long lastKey;

    Result encode(BufferedImage img, float quality) throws IOException {
        int w = img.getWidth(), h = img.getHeight();
        int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        long now = System.currentTimeMillis();
        if (prev == null || w != pw || h != ph || quality != prevQuality || now - lastKey > KEYFRAME_EVERY_MS) {
            return full(img, px, w, h, quality, now);
        }
        int cols = (w + TILE - 1) / TILE, rows = (h + TILE - 1) / TILE;
        boolean[] changed = new boolean[cols * rows];
        int count = 0;
        for (int ty = 0; ty < rows; ty++) {
            for (int tx = 0; tx < cols; tx++) {
                if (tileChanged(px, tx * TILE, ty * TILE, w, h)) {
                    changed[ty * cols + tx] = true;
                    count++;
                }
            }
        }
        if (count == 0) return new Result(null, null);
        if (count > cols * rows * FULL_IF_CHANGED) return full(img, px, w, h, quality, now);

        List<Protocol.Tile> tiles = new ArrayList<>();
        for (int ty = 0; ty < rows; ty++) {
            int tx = 0;
            while (tx < cols) {
                if (!changed[ty * cols + tx]) { tx++; continue; }
                int start = tx;
                while (tx < cols && changed[ty * cols + tx]) tx++;  // gộp các ô liền nhau trên một hàng
                int x = start * TILE, y = ty * TILE;
                int rw = Math.min(tx * TILE, w) - x, rh = Math.min(y + TILE, h) - y;
                tiles.add(new Protocol.Tile(x, y, ScreenCapturer.jpeg(img.getSubimage(x, y, rw, rh), quality)));
            }
        }
        System.arraycopy(px, 0, prev, 0, px.length);
        return new Result(null, tiles);
    }

    private Result full(BufferedImage img, int[] px, int w, int h, float quality, long now) throws IOException {
        byte[] jpeg = ScreenCapturer.jpeg(img, quality);
        prev = px.clone();
        pw = w; ph = h; prevQuality = quality; lastKey = now;
        return new Result(jpeg, null);
    }

    private boolean tileChanged(int[] px, int x0, int y0, int w, int h) {
        int x1 = Math.min(x0 + TILE, w), y1 = Math.min(y0 + TILE, h);
        for (int y = y0; y < y1; y++) {
            int o = y * w;
            for (int x = x0; x < x1; x++) {
                if (px[o + x] != prev[o + x]) return true;
            }
        }
        return false;
    }
}
