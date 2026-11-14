package com.ppap2.model;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** テキストメモ（Subtype=FreeText）。PDF上に常時表示される短文メモ。 */
public final class TextMemoAnnotation extends PdfAnnotationObject {

    /** 規定の外観名（ゴシック系）。 */
    public static final String FONT_GOTHIC = "gothic";
    /** 明朝系の外観名。 */
    public static final String FONT_MINCHO = "mincho";
    /** 新規作成時・色情報が無い場合の既定色（赤字）。 */
    public static final Color DEFAULT_COLOR = Color.rgb(220, 40, 40);

    /**
     * 境界線スタイル（改修）。ダッシュパターンは PDF・JavaFX 共通
     * （線幅1ptあたりの描画単位。実線・境界線なしは空配列）。
     */
    public enum BorderStyle {
        /** 境界線なし（既定）。 */
        NONE("境界線なし", new float[0]),
        /** 実線。 */
        SOLID("実線", new float[0]),
        /** 破線。 */
        DASH("破線", new float[]{3, 2}),
        /** 一点鎖線（長い破線と点の繰り返し）。 */
        DASH_DOT("一点鎖線", new float[]{5, 2, 1, 2}),
        /** 二点鎖線（長い破線と2つの点の繰り返し）。 */
        DASH_DOT_DOT("二点鎖線", new float[]{5, 2, 1, 2, 1, 2});

        private final String label;
        private final float[] dashPattern;

        BorderStyle(String label, float[] dashPattern) {
            this.label = label;
            this.dashPattern = dashPattern;
        }

        /** メニュー表示名。 */
        public String getLabel() {
            return label;
        }

        /** 描画用ダッシュパターン（呼び出し側で変更しても enum に影響しない）。 */
        public float[] getDashPattern() {
            return dashPattern.clone();
        }

        /** 保存文字列から復元する。無効・未設定は境界線なし。 */
        public static BorderStyle of(String name) {
            for (BorderStyle style : values()) {
                if (style.name().equals(name)) {
                    return style;
                }
            }
            return NONE;
        }
    }

    private String text;
    private String fontFamily;
    private float fontSize;
    /** 回転角（度・時計回り、0/90/180/270）。 */
    private int rotation;
    /** 境界線色（null = カラーなし）。既定はカラーなし。 */
    private Color borderColor;
    /** 境界線スタイル（改修）。既定は境界線なし。境界線は色とスタイル両方が設定されたときだけ描く。 */
    private BorderStyle borderStyle;
    /** 塗りつぶし色（null = カラーなし）。既定は無し。 */
    private Color fillColor;
    /** 不透明度（0.05〜1.0）。 */
    private double opacity;

    public TextMemoAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            String text, String fontFamily, float fontSize, int rotation) {
        // 改修: 新規作成時の境界線色はカラーなし（null）で境界線スタイルも「境界線なし」。
        this(original, bounds, color, text, fontFamily, fontSize, rotation,
                1.0, null, null, BorderStyle.NONE);
    }

    /** 全属性を指定するコンストラクタ（読み込み用。改修: 境界線スタイル）。 */
    public TextMemoAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            String text, String fontFamily, float fontSize, int rotation,
            double opacity, Color fillColor, Color borderColor, BorderStyle borderStyle) {
        super(original, bounds, color);
        this.text = text == null ? "" : text;
        this.fontFamily = fontFamily == null ? FONT_GOTHIC : fontFamily;
        this.fontSize = fontSize <= 0 ? 12 : fontSize;
        this.rotation = rotation;
        this.opacity = opacity <= 0 ? 1.0 : Math.min(1, opacity);
        this.fillColor = fillColor;
        this.borderColor = borderColor;
        this.borderStyle = borderStyle == null ? BorderStyle.NONE : borderStyle;
    }

    public TextMemoAnnotation(Rectangle2D bounds, String text, Color color,
            String fontFamily, float fontSize) {
        this(null, bounds, color, text, fontFamily, fontSize, 0);
    }

    @Override
    public String getSubtype() {
        return "FreeText";
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text == null ? "" : text;
        markDirty();
    }

    public String getFontFamily() {
        return fontFamily;
    }

    public void setFontFamily(String fontFamily) {
        this.fontFamily = fontFamily == null ? FONT_GOTHIC : fontFamily;
        markDirty();
    }

    public float getFontSize() {
        return fontSize;
    }

    public void setFontSize(float fontSize) {
        this.fontSize = Math.max(6, fontSize);
        markDirty();
    }

    public int getRotation() {
        return rotation;
    }

    public void setRotation(int rotation) {
        int normalized = Math.floorMod(rotation, 360);
        this.rotation = normalized / 90 * 90;
        markDirty();
    }

    /** 境界線色（null = カラーなし）。 */
    public Color getBorderColor() {
        return borderColor;
    }

    public void setBorderColor(Color borderColor) {
        this.borderColor = borderColor;
        markDirty();
    }

    /** 境界線スタイル（改修。既定は境界線なし）。 */
    public BorderStyle getBorderStyle() {
        return borderStyle;
    }

    public void setBorderStyle(BorderStyle borderStyle) {
        this.borderStyle = borderStyle == null ? BorderStyle.NONE : borderStyle;
        markDirty();
    }

    /** 塗りつぶし色（null = カラーなし）。 */
    public Color getFillColor() {
        return fillColor;
    }

    public void setFillColor(Color fillColor) {
        this.fillColor = fillColor;
        markDirty();
    }

    /** 不透明度（0.05〜1.0）。 */
    public double getOpacity() {
        return opacity;
    }

    public void setOpacity(double opacity) {
        this.opacity = Math.max(0.05, Math.min(1, opacity));
        markDirty();
    }

    /** 90度時計回りに回転する（外接矩形の中心を保ち幅高さを入れ替える）。 */
    public void rotateBy90() {
        setRotation(rotation + 90);
        swapBounds();
    }

    /** 90度反時計回りに回転する（undo用）。 */
    public void rotateByMinus90() {
        setRotation(rotation - 90);
        swapBounds();
    }

    private void swapBounds() {
        Rectangle2D b = getBounds();
        double cx = b.getMinX() + b.getWidth() / 2;
        double cy = b.getMinY() + b.getHeight() / 2;
        double w = b.getWidth();
        double h = b.getHeight();
        setBounds(new Rectangle2D(cx - h / 2, cy - w / 2, h, w));
    }

    @Override
    public PdfAnnotationObject copy() {
        return new TextMemoAnnotation(null, getBounds(), getColor(), text, fontFamily,
                fontSize, rotation, opacity, fillColor, borderColor, borderStyle);
    }
}
