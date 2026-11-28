package com.ppap2.adapter;

import java.awt.geom.AffineTransform;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.io.IOException;

import org.apache.fontbox.ttf.CmapLookup;
import org.apache.fontbox.ttf.GlyphData;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.util.Matrix;

import com.ppap2.model.ArrowStyle;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * annotation の appearance stream（AP）を自前生成する。
 *
 * <p>BBox の原点は annotation /Rect の左下と一致させる（内容は
 * 「ユーザー座標 - Rect左下」のローカル座標で描く）。NeedAppearances は使わない。</p>
 */
public final class AppearanceStreamGenerator implements AutoCloseable {

    /** 円のベジェ近似係数。 */
    private static final double KAPPA = 0.5522847498;

    private final PDDocument document;
    private final MemoFontResolver fontResolver;

    public AppearanceStreamGenerator(PDDocument document) {
        this.document = document;
        this.fontResolver = new MemoFontResolver();
    }

    @Override
    public void close() {
        fontResolver.close();
    }

    /** モデルの内容から normal appearance を生成して annotation へ設定する。 */
    public void generate(PdfAnnotationObject model, PDAnnotation annotation) throws IOException {
        switch (model) {
            case CommentAnnotation comment -> generateCommentIcon(comment, annotation);
            case TextMemoAnnotation memo -> generateFreeText(memo, annotation);
            case HighlightAnnotation highlight -> generateHighlight(highlight, annotation);
            case InkAnnotation ink -> generateInk(ink, annotation);
            case LineAnnotation line -> generateLine(line, annotation);
            case SquareAnnotation square -> generateSquare(square, annotation);
            case CircleAnnotation circle -> generateCircle(circle, annotation);
            case ImageAnnotation image -> generateImage(image, annotation);
            default -> throw new IOException("appearance生成未対応: " + model.getSubtype());
        }
    }

    // PDFBox 標準のサブセット埋め込みは showText 時に使用文字を追跡するため、
    // 事前の文字収集は不要。

    // ------------------------------------------------------------ Text icon

    private void generateCommentIcon(CommentAnnotation model, PDAnnotation annotation)
            throws IOException {
        double w = Math.max(8, model.getBounds().getWidth());
        double h = Math.max(8, model.getBounds().getHeight());
        PDAppearanceStream form = createForm(annotation, (float) w, (float) h);
        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            Color color = model.getColor();
            cs.setNonStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            // 吹き出し本体
            cs.moveTo((float) (w * 0.25), 3.5f);
            cs.lineTo((float) (w * 0.75), 3.5f);
            cs.lineTo((float) (w - 2.5), (float) (h * 0.3));
            cs.lineTo((float) (w - 2.5), (float) (h - 2.5));
            cs.lineTo((float) (w * 0.75), (float) (h - 2.5));
            cs.lineTo((float) (w * 0.25), (float) (h - 2.5));
            cs.lineTo(2.5f, (float) (h - 2.5));
            cs.lineTo(2.5f, (float) (h * 0.3));
            cs.closePath();
            cs.fill();
            // 尻尾（左下）
            cs.moveTo((float) (w * 0.25), 3.5f);
            cs.lineTo((float) (w * 0.10), 0.5f);
            cs.lineTo((float) (w * 0.45), 3.5f);
            cs.closePath();
            cs.fill();
            // 中央の白点（コメントアイコンらしさ）
            cs.setNonStrokingColor(1f, 1f, 1f);
            cs.addRect((float) (w * 0.5 - 1.5), (float) (h * 0.62), 3f, 3f);
            cs.fill();
        }
    }

    // --------------------------------------------------------------- FreeText

    private void generateFreeText(TextMemoAnnotation model, PDAnnotation annotation)
            throws IOException {
        double w = model.getBounds().getWidth();
        double h = model.getBounds().getHeight();
        PDAppearanceStream form = createForm(annotation, (float) w, (float) h);
        // 改修: 埋め込みフォントを使わず、グリフのベクターアウトラインで描画する。
        // Acrobat は注釈の appearance に埋め込みフォントがあると「埋め込みフォントを
        // 抽出できません」と警告し、フォントによってはテキストが表示されない。
        boolean hasText = !model.getText().isBlank();
        TrueTypeFont font = hasText ? fontResolver.resolve(model.getFontFamily()) : null;

        float fontSize = model.getFontSize();
        float ascent = fontSize * 0.88f;
        // 行の高さ＝フォントサイズ×行間倍率（改修）
        float lineH = fontSize * (float) model.getLineSpacing();
        Color color = model.getColor();
        String[] lines = model.getText().split("\n", -1);

        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            // 改修: 不透明度（ExtGState）
            applyOpacity(form, cs, model.getOpacity());
            // 改修: 塗りつぶし色（カラーなしのときは描かない）
            Color fill = model.getFillColor();
            if (fill != null) {
                cs.setNonStrokingColor((float) fill.getRed(), (float) fill.getGreen(),
                        (float) fill.getBlue());
                cs.addRect(0, 0, (float) w, (float) h);
                cs.fill();
            }
            // 改修: 境界線は色＋スタイル両方が設定されたときだけ描く
            // （境界線なし・カラーなしは描かない。線は BBox 内側に描く）
            Color border = model.getBorderColor();
            TextMemoAnnotation.BorderStyle borderStyle = model.getBorderStyle();
            if (border != null && borderStyle != TextMemoAnnotation.BorderStyle.NONE
                    && w > 1 && h > 1) {
                cs.setStrokingColor((float) border.getRed(), (float) border.getGreen(),
                        (float) border.getBlue());
                cs.setLineWidth(1);
                float[] dash = borderStyle.getDashPattern();
                if (dash.length > 0) {
                    cs.setLineDashPattern(dash, 0);
                }
                cs.addRect(0.5f, 0.5f, (float) w - 1, (float) h - 1);
                cs.stroke();
            }
            cs.setNonStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            for (int i = 0; i < lines.length; i++) {
                if (font == null || lines[i].isEmpty()) {
                    continue;
                }
                Matrix tm = textMatrix(model.getRotation(), i, ascent, lineH, (float) w, (float) h);
                drawOutlineText(cs, font, lines[i], fontSize, tm);
            }
        }
    }

    /** 1行分の文字をグリフアウトラインで描画する。 */
    private void drawOutlineText(PDPageContentStream cs, TrueTypeFont font, String text,
            float fontSize, Matrix tm) throws IOException {
        GeneralPath path = buildLinePath(font, text, fontSize);
        if (path == null) {
            return;
        }
        cs.saveGraphicsState();
        cs.transform(tm);
        fillPath(cs, path);
        cs.restoreGraphicsState();
    }

    /**
     * 文字列をグリフのベクターアウトライン（テキスト空間・ベースライン原点）へ変換する。
     * 描くグリフが無い場合は null。
     */
    private static GeneralPath buildLinePath(TrueTypeFont font, String text, float fontSize)
            throws IOException {
        CmapLookup cmap = font.getUnicodeCmapLookup(false);
        if (cmap == null) {
            return null;
        }
        double scale = fontSize / (double) font.getUnitsPerEm();
        GeneralPath result = new GeneralPath(Path2D.WIND_NON_ZERO);
        double penX = 0;
        for (int codePoint : text.codePoints().toArray()) {
            int gid = cmap.getGlyphId(codePoint);
            GlyphData glyph = font.getGlyph().getGlyph(gid);
            if (glyph != null) {
                GeneralPath glyphPath = glyph.getPath();
                if (glyphPath != null) {
                    AffineTransform at = new AffineTransform();
                    at.translate(penX, 0);
                    at.scale(scale, scale);
                    result.append(glyphPath.getPathIterator(at), false);
                }
            }
            penX += font.getAdvanceWidth(gid) * scale;
        }
        return result.getCurrentPoint() == null ? null : result;
    }

    /** GeneralPath を PDF の塗りつぶしパスとして出力する（非ゼロワインディング）。 */
    private static void fillPath(PDPageContentStream cs, GeneralPath path) throws IOException {
        double[] c = new double[6];
        double startX = 0;
        double startY = 0;
        double currX = 0;
        double currY = 0;
        boolean emitted = false;
        for (PathIterator it = path.getPathIterator(null); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> {
                    cs.moveTo((float) c[0], (float) c[1]);
                    startX = currX = c[0];
                    startY = currY = c[1];
                    emitted = true;
                }
                case PathIterator.SEG_LINETO -> {
                    cs.lineTo((float) c[0], (float) c[1]);
                    currX = c[0];
                    currY = c[1];
                }
                case PathIterator.SEG_QUADTO -> {
                    // PDF に2次ベジェは無いため3次ベジェへ変換する
                    double qx = c[0];
                    double qy = c[1];
                    double x = c[2];
                    double y = c[3];
                    double c1x = currX + 2.0 / 3.0 * (qx - currX);
                    double c1y = currY + 2.0 / 3.0 * (qy - currY);
                    double c2x = x + 2.0 / 3.0 * (qx - x);
                    double c2y = y + 2.0 / 3.0 * (qy - y);
                    cs.curveTo((float) c1x, (float) c1y,
                            (float) c2x, (float) c2y, (float) x, (float) y);
                    currX = x;
                    currY = y;
                }
                case PathIterator.SEG_CUBICTO -> {
                    cs.curveTo((float) c[0], (float) c[1], (float) c[2], (float) c[3],
                            (float) c[4], (float) c[5]);
                    currX = c[4];
                    currY = c[5];
                }
                case PathIterator.SEG_CLOSE -> {
                    cs.closePath();
                    currX = startX;
                    currY = startY;
                }
                default -> {
                }
            }
        }
        if (emitted) {
            cs.fill();
        }
    }

    /**
     * 回転を考慮したテキスト行列（appearance空間はY軸上向き、BBox = Rect）。
     * 回転角は画面上で時計回り（0/90/180/270）。
     */
    private Matrix textMatrix(int rotation, int lineIndex, float ascent, float lineH, float w,
            float h) {
        float lineOffset = ascent + lineIndex * lineH;
        return switch (rotation) {
            // 上から1行目：y = h - 行オフセット
            case 0 -> new Matrix(1, 0, 0, 1, 0, h - lineOffset);
            // 画面下向きに読み進める
            case 90 -> new Matrix(0, -1, 1, 0, w - lineOffset, h);
            // 上下反転
            case 180 -> new Matrix(-1, 0, 0, -1, w, lineOffset);
            // 画面上向きに読み、行は右→左へ積む
            case 270 -> new Matrix(0, 1, -1, 0, w - lineOffset, 0);
            default -> new Matrix(1, 0, 0, 1, 0, h - lineOffset);
        };
    }

    // -------------------------------------------------------------- Highlight

    private void generateHighlight(HighlightAnnotation model, PDAnnotation annotation)
            throws IOException {
        Rectangle2D bounds = model.getBounds();
        double w = bounds.getWidth();
        double h = bounds.getHeight();
        PDAppearanceStream form = createForm(annotation, (float) w, (float) h);
        Color color = model.getColor();

        PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
        gs.setNonStrokingAlphaConstant((float) color.getOpacity());
        gs.setBlendMode(org.apache.pdfbox.pdmodel.graphics.blend.BlendMode.MULTIPLY);
        PDResources resources = form.getResources();
        COSName gsName = resources.add(gs);

        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            // 改修: gs 演算子の直後に続くオペランドが "gs" に連結されて
            // 未知の演算子（gs1 等）にならないよう、末尾に改行を置く。
            // 連結すると Acrobat は appearance 全体を無効化して注釈が非表示になる。
            cs.appendRawCommands("/" + gsName.getName() + " gs\n");
            cs.setNonStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            for (Rectangle2D q : model.getQuads()) {
                cs.addRect((float) (q.getMinX() - bounds.getMinX()),
                        (float) (q.getMinY() - bounds.getMinY()),
                        (float) q.getWidth(), (float) q.getHeight());
            }
            cs.fill();
        }
    }

    // -------------------------------------------------------------------- Ink

    private void generateInk(InkAnnotation model, PDAnnotation annotation) throws IOException {
        Rectangle2D bounds = model.getBounds();
        PDAppearanceStream form = createForm(annotation,
                (float) bounds.getWidth(), (float) bounds.getHeight());
        Color color = model.getColor();

        PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
        gs.setStrokingAlphaConstant((float) model.getOpacity());
        gs.setNonStrokingAlphaConstant((float) model.getOpacity());
        COSName gsName = form.getResources().add(gs);

        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            // 改修: gs 演算子の直後に続くオペランドが "gs" に連結されて
            // 未知の演算子（gs0.5 等）にならないよう、末尾に改行を置く。
            cs.appendRawCommands("/" + gsName.getName() + " gs\n");
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            cs.setLineWidth(Math.max(0.3f, model.getStrokeWidth()));
            for (InkStroke stroke : model.getStrokes()) {
                drawStroke(cs, stroke, bounds);
            }
        }
    }

    private void drawStroke(PDPageContentStream cs, InkStroke stroke, Rectangle2D bounds)
            throws IOException {
        if (stroke.getPoints().isEmpty()) {
            return;
        }
        boolean first = true;
        for (InkPoint p : stroke.getPoints()) {
            float x = (float) (p.getX() - bounds.getMinX());
            float y = (float) (p.getY() - bounds.getMinY());
            if (first) {
                cs.moveTo(x, y);
                first = false;
            } else {
                cs.lineTo(x, y);
            }
        }
        if (stroke.getPoints().size() == 1) {
            // 1点のみの場合は点を打つ
            InkPoint p = stroke.getPoints().get(0);
            cs.moveTo((float) (p.getX() - bounds.getMinX()),
                    (float) (p.getY() - bounds.getMinY()) - 0.1f);
            cs.lineTo((float) (p.getX() - bounds.getMinX()),
                    (float) (p.getY() - bounds.getMinY()) + 0.1f);
        }
        cs.stroke();
    }

    // ------------------------------------------------------------------- Line

    private void generateLine(LineAnnotation model, PDAnnotation annotation) throws IOException {
        Rectangle2D bounds = model.getBounds();
        PDAppearanceStream form = createForm(annotation,
                (float) bounds.getWidth(), (float) bounds.getHeight());
        Color color = model.getColor();

        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            applyOpacity(form, cs, model.getOpacity());
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            cs.setLineWidth(Math.max(0.3f, model.getStrokeWidth()));
            Point2D start = local(model.getStart(), bounds);
            Point2D end = local(model.getEnd(), bounds);
            // 矢じり（▲）の底辺中央まで線端を短縮する（矢先から線がはみ出すのを防ぐ）。
            // 矢じり自体は true の端点から描くため、短縮は本体線のみに適用する。
            double arrowSize = Math.max(8, model.getStrokeWidth() * 3);
            ArrowStyle style = model.getArrowStyle();
            Point2D lineStart = start;
            Point2D lineEnd = end;
            if (style == ArrowStyle.START_ARROW || style == ArrowStyle.BOTH_ARROW) {
                lineStart = trimToArrowBase(end, start, arrowSize);
            }
            if (style == ArrowStyle.END_ARROW || style == ArrowStyle.BOTH_ARROW) {
                lineEnd = trimToArrowBase(start, end, arrowSize);
            }
            cs.moveTo((float) lineStart.getX(), (float) lineStart.getY());
            cs.lineTo((float) lineEnd.getX(), (float) lineEnd.getY());
            cs.stroke();
            drawArrowHeads(cs, model, start, end);
        }
    }

    private void drawArrowHeads(PDPageContentStream cs, LineAnnotation model, Point2D start,
            Point2D end) throws IOException {
        double size = Math.max(8, model.getStrokeWidth() * 3);
        ArrowStyle style = model.getArrowStyle();
        Color color = model.getColor();
        if (style == ArrowStyle.START_ARROW || style == ArrowStyle.BOTH_ARROW) {
            drawArrowHead(cs, color, end, start, size);
        }
        if (style == ArrowStyle.END_ARROW || style == ArrowStyle.BOTH_ARROW) {
            drawArrowHead(cs, color, start, end, size);
        }
    }

    /** tip が先端、from が線のもう一方の端。▲（塗り潰し三角形）を描く。 */
    private void drawArrowHead(PDPageContentStream cs, Color color, Point2D from, Point2D tip,
            double size) throws IOException {
        Point2D dir = from.subtract(tip).normalize().multiply(size);
        Point2D left = tip.add(rotate(dir, Math.toRadians(28)));
        Point2D right = tip.add(rotate(dir, Math.toRadians(-28)));
        cs.setNonStrokingColor((float) color.getRed(), (float) color.getGreen(),
                (float) color.getBlue());
        cs.moveTo((float) left.getX(), (float) left.getY());
        cs.lineTo((float) tip.getX(), (float) tip.getY());
        cs.lineTo((float) right.getX(), (float) right.getY());
        cs.closePath();
        cs.fill();
    }

    private static Point2D rotate(Point2D v, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Point2D(v.getX() * cos - v.getY() * sin, v.getX() * sin + v.getY() * cos);
    }

    /** tip を矢じりの先端として、線端を矢じりの底辺中央（tip から size 手前）へ短縮する。 */
    private static Point2D trimToArrowBase(Point2D from, Point2D tip, double size) {
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length <= 0) {
            return tip;
        }
        // 線長が矢じりより短い場合は半分まで（長さ0・反転を防ぐ）
        double trim = Math.min(size, length / 2);
        return tip.add(back.multiply(trim / length));
    }

    // ---------------------------------------------------------- Square/Circle

    private void generateSquare(SquareAnnotation model, PDAnnotation annotation)
            throws IOException {
        Rectangle2D bounds = model.getBounds();
        float w = (float) bounds.getWidth();
        float h = (float) bounds.getHeight();
        PDAppearanceStream form = createForm(annotation, w, h);
        Color color = model.getColor();
        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            applyOpacity(form, cs, model.getOpacity());
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            cs.setLineWidth(Math.max(0.3f, model.getStrokeWidth()));
            cs.addRect(0, 0, w, h);
            cs.stroke();
        }
    }

    private void generateCircle(CircleAnnotation model, PDAnnotation annotation)
            throws IOException {
        Rectangle2D bounds = model.getBounds();
        float w = (float) bounds.getWidth();
        float h = (float) bounds.getHeight();
        PDAppearanceStream form = createForm(annotation, w, h);
        Color color = model.getColor();
        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            applyOpacity(form, cs, model.getOpacity());
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            cs.setLineWidth(Math.max(0.3f, model.getStrokeWidth()));
            drawEllipse(cs, w / 2, h / 2, w / 2, h / 2);
            cs.stroke();
        }
    }

    // ----------------------------------------------------------------- Image

    /** 画像注釈（Subtype=Stamp）。JPEGはDCT、それ以外は可逆圧縮で埋め込む（仕様22）。 */
    private void generateImage(ImageAnnotation model, PDAnnotation annotation) throws IOException {
        Rectangle2D bounds = model.getBounds();
        float bw = (float) bounds.getWidth();
        float bh = (float) bounds.getHeight();
        PDAppearanceStream form = createForm(annotation, bw, bh);

        // 回転時は元の縦横で描いてから中心周りに回転する
        int rotation = Math.floorMod((int) Math.round(model.getRotation()), 360);
        float iw = bw;
        float ih = bh;
        if (rotation == 90 || rotation == 270) {
            iw = bh;
            ih = bw;
        }
        PDImageXObject xobject = createImageXObject(model);
        COSName name = form.getResources().add(xobject);
        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            if (rotation != 0) {
                // 画面上の時計回り = appearance空間（Y上向き）の反時計回り（-rotation）。
                // 改修: PDFBox の A.multiply(B) は「Aを先に適用してからB」の意味のため、
                // 中心へ移動 → 回転 → 中心へ戻す の順に並べる。従来は逆順に合成して
                // 画像が BBox 外の負座標へ写り、Acrobat で全く表示されなかった。
                Matrix m = Matrix.getTranslateInstance(-bw / 2, -bh / 2)
                        .multiply(Matrix.getRotateInstance(-Math.toRadians(rotation), 0, 0))
                        .multiply(Matrix.getTranslateInstance(bw / 2, bh / 2));
                cs.transform(m);
            }
            cs.drawImage(xobject, (bw - iw) / 2, (bh - ih) / 2, iw, ih);
        }
    }

    /** モデルの画像を画像XObjectへ変換する。 */
    private PDImageXObject createImageXObject(ImageAnnotation model) throws IOException {
        java.awt.image.BufferedImage bimg =
                SwingFXUtils.fromFXImage(model.getImage(), null);
        if ("jpeg".equals(model.getFormat())) {
            return JPEGFactory.createFromImage(document, bimg);
        }
        return LosslessFactory.createFromImage(document, bimg);
    }

    /** 4本のベジェ曲線で楕円を描く。 */
    private void drawEllipse(PDPageContentStream cs, float cx, float cy, float rx, float ry)
            throws IOException {
        float kx = (float) (rx * KAPPA);
        float ky = (float) (ry * KAPPA);
        cs.moveTo(cx - rx, cy);
        cs.curveTo(cx - rx, cy + ky, cx - kx, cy + ry, cx, cy + ry);
        cs.curveTo(cx + kx, cy + ry, cx + rx, cy + ky, cx + rx, cy);
        cs.curveTo(cx + rx, cy - ky, cx + kx, cy - ry, cx, cy - ry);
        cs.curveTo(cx - kx, cy - ry, cx - rx, cy - ky, cx - rx, cy);
        cs.closePath();
    }

    // ---------------------------------------------------------------- common

    /**
     * 不透明度1未満を appearance の ExtGState へ焼き込む（他ツールの慣行と同じく
     * annotation 辞書の /CA と同じ値を併記する。どちらかのみを参照するビューアでも
     * 正しい濃さで表示される）。
     */
    private void applyOpacity(PDAppearanceStream form, PDPageContentStream cs, double opacity)
            throws IOException {
        if (opacity >= 1) {
            return;
        }
        PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
        gs.setStrokingAlphaConstant((float) opacity);
        gs.setNonStrokingAlphaConstant((float) opacity);
        COSName gsName = form.getResources().add(gs);
        // 改修: 末尾に改行を置き、後続オペランドの "gs" への連結を防ぐ
        cs.appendRawCommands("/" + gsName.getName() + " gs\n");
    }

    private Point2D local(Point2D p, Rectangle2D bounds) {
        return new Point2D(p.getX() - bounds.getMinX(), p.getY() - bounds.getMinY());
    }

    private PDAppearanceStream createForm(PDAnnotation annotation, float w, float h) {
        PDAppearanceStream form = new PDAppearanceStream(document);
        form.setBBox(new PDRectangle(w, h));
        form.setResources(new PDResources());
        PDAppearanceDictionary ap = new PDAppearanceDictionary();
        ap.setNormalAppearance(form);
        annotation.setAppearance(ap);
        return form;
    }
}
