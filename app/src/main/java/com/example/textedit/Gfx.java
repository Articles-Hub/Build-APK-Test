package com.example.textedit;

/**
 * Bề mặt vẽ tối thiểu cho các cảnh hoạt hình "Xem thử" trong Cài đặt ({@link PreviewScenes}). Không phụ thuộc Android
 * nên cùng một mã vẽ cảnh chạy được cả trên Canvas thật (xem {@link SettingPreviewDialog}) lẫn Java2D khi kiểm thử trên
 * máy tính, nơi từng khung hình được xuất ra ảnh PNG để soát bằng mắt.
 *
 * Toạ độ tính bằng pixel, gốc ở góc trên trái, trục y hướng xuống. Màu dạng ARGB.
 */
interface Gfx {

    /** Chiều rộng / cao vùng vẽ (px). */
    float w();

    float h();

    /** Mật độ điểm ảnh: 1 dp = d() px. */
    float d();

    /** Hình chữ nhật đặc; radius &gt; 0 thì bo góc. */
    void fill(float l, float t, float r, float b, float radius, int argb);

    /** Viền hình chữ nhật. */
    void stroke(float l, float t, float r, float b, float radius, float width, int argb);

    /** Đoạn thẳng, đầu tròn. */
    void line(float x1, float y1, float x2, float y2, float width, int argb);

    /** Đa giác đặc: xy = x0, y0, x1, y1, ... */
    void poly(float[] xy, int argb);

    /** Chữ đơn cách (monospace); y là đường cơ sở. */
    void text(String s, float x, float y, float size, int argb);

    float measure(String s, float size);

    /** Lưu / khôi phục trạng thái vùng cắt và phép tịnh tiến (như Canvas.save / restore). */
    void save();

    void restore();

    void translate(float dx, float dy);

    /** Thu hẹp vùng vẽ vào hình chữ nhật (bo góc nếu radius &gt; 0) cho tới khi {@link #restore()}. */
    void clip(float l, float t, float r, float b, float radius);
}
