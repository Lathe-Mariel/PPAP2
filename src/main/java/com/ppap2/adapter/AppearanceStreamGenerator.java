/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.ppap2.adapter;

import java.awt.geom.AffineTransform;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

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

import com.ppap2.model.LineEnding;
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
import com.ppap2.model.StrikeoutAnnotation;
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
            case CommentAnnotation comment -> {
                // 改修: Acrobat 標準の「コメント」アイコン（/Name=Comment）で表示させるため、
                // 独自の appearance stream は生成せず、既存の /AP も取り除く。
                // /AP が無い注釈は Acrobat が /Name に応じた標準アイコンを生成する。
                annotation.getCOSObject().removeItem(COSName.AP);
            }
            case TextMemoAnnotation memo -> generateFreeText(memo, annotation);
            case HighlightAnnotation highlight -> generateHighlight(highlight, annotation);
            case StrikeoutAnnotation strikeout -> generateStrikeout(strikeout, annotation);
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
        // 改修: 本文を注釈の幅で折り返す。画面上（TextMemoNode の wrappingWidth）と
        // 同じく枠内へ収める。従来は改行文字だけで行を分けていたため、長い本文が
        // 1行のまま枠外まで描かれ、appearance の BBox で切り落とされて
        // Acrobat では先頭の一部しか表示されなかった。
        boolean sideways = model.getRotation() == 90 || model.getRotation() == 270;
        List<String> lines = wrapText(font, model.getText(), fontSize,
                Math.max(1, sideways ? h : w));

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
            for (int i = 0; i < lines.size(); i++) {
                if (font == null || lines.get(i).isEmpty()) {
                    continue;
                }
                Matrix tm = textMatrix(model.getRotation(), i, ascent, lineH, (float) w, (float) h);
                drawOutlineText(cs, font, lines.get(i), fontSize, tm);
            }
        }
    }

    /**
     * テキストメモを枠幅で折り返したときに、行を積む方向（通常は高さ）へ
     * 必要な長さを返す（改修）。空メモは0。保存時に枠が足りなければ拡張する。
     */
    public double requiredLineExtent(TextMemoAnnotation model) throws IOException {
        if (model.getText().isBlank()) {
            return 0;
        }
        TrueTypeFont font = fontResolver.resolve(model.getFontFamily());
        if (font == null) {
            return 0;
        }
        double w = model.getBounds().getWidth();
        double h = model.getBounds().getHeight();
        boolean sideways = model.getRotation() == 90 || model.getRotation() == 270;
        List<String> lines = wrapText(font, model.getText(), model.getFontSize(),
                Math.max(1, sideways ? h : w));
        if (lines.isEmpty()) {
            return 0;
        }
        float fontSize = model.getFontSize();
        double lineH = fontSize * model.getLineSpacing();
        // 先頭行のアセント＋行間＋最終行のディセント
        return fontSize * 0.88 + (lines.size() - 1) * lineH + fontSize * 0.22;
    }

    /**
     * 本文を注釈の幅（maxWidth）で折り返した行リストを返す（改修）。
     *
     * <p>画面上の JavaFX Text（{@code setWrappingWidth}）と同じく、明示的な改行
     * （CR/LF）を尊重しつつ、幅を超える文字を次行へ送る。日本語などの文字単位で
     * 折り返し、欧文は空白区切りの語をなるべく分割しない。フォントが解決できない
     * 場合・幅が不正な場合は改行のみで分割する。</p>
     */
    private static List<String> wrapText(TrueTypeFont font, String text, float fontSize,
            double maxWidth) throws IOException {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        // PDF の本文は CR/CRLF を含むことがある（Acrobat 製テキストボックス等）
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        CmapLookup cmap = font == null ? null : font.getUnicodeCmapLookup(false);
        for (String paragraph : normalized.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                result.add("");
            } else {
                wrapParagraph(paragraph, font, cmap, fontSize, maxWidth, result);
            }
        }
        return result;
    }

    /** 1段落を幅で折り返して out へ追加する。 */
    private static void wrapParagraph(String paragraph, TrueTypeFont font, CmapLookup cmap,
            float fontSize, double maxWidth, List<String> out) throws IOException {
        if (font == null || cmap == null) {
            out.add(paragraph);
            return;
        }
        double scale = fontSize / (double) font.getUnitsPerEm();
        int lineCountBefore = out.size();
        StringBuilder line = new StringBuilder();
        double lineWidth = 0;
        for (String token : tokenize(paragraph)) {
            double tokenWidth = measure(token, font, cmap, scale);
            if (" ".equals(token)) {
                // 行頭の空白は捨てる。行末に余った空白も flush 時に除去する
                if (!line.isEmpty() && lineWidth + tokenWidth <= maxWidth) {
                    line.append(' ');
                    lineWidth += tokenWidth;
                }
                continue;
            }
            if (lineWidth + tokenWidth <= maxWidth) {
                line.append(token);
                lineWidth += tokenWidth;
                continue;
            }
            if (!line.isEmpty()) {
                flushLine(line, out);
            }
            if (tokenWidth <= maxWidth) {
                line.append(token);
                lineWidth = tokenWidth;
            } else {
                // 語が1行に収まらない場合は文字単位で分割する
                lineWidth = splitLongToken(token, font, cmap, scale, maxWidth, out, line);
            }
        }
        if (!line.isEmpty()) {
            flushLine(line, out);
        } else if (out.size() == lineCountBefore) {
            // 空白だけの段落も1行（空行）として残す
            out.add("");
        }
    }

    /** 幅を超える長い語を文字単位で分割する。戻り値は line に残った部分の幅。 */
    private static double splitLongToken(String token, TrueTypeFont font, CmapLookup cmap,
            double scale, double maxWidth, List<String> out, StringBuilder line)
            throws IOException {
        double lineWidth = 0;
        for (int i = 0; i < token.length(); ) {
            int cp = token.codePointAt(i);
            i += Character.charCount(cp);
            String ch = new String(Character.toChars(cp));
            double w = measure(ch, font, cmap, scale);
            if (!line.isEmpty() && lineWidth + w > maxWidth) {
                flushLine(line, out);
                lineWidth = 0;
            }
            line.append(ch);
            lineWidth += w;
        }
        return lineWidth;
    }

    /** 行末の空白を除去して1行として確定する。 */
    private static void flushLine(StringBuilder line, List<String> out) {
        int end = line.length();
        while (end > 0 && line.charAt(end - 1) == ' ') {
            end--;
        }
        out.add(line.substring(0, end));
        line.setLength(0);
    }

    /**
     * 段落を折り返し単位へ分割する。空白は1つずつ、日本語などは1文字ずつ、
     * それ以外（欧文）は空白までの連続した語として扱う。
     */
    private static List<String> tokenize(String paragraph) {
        List<String> tokens = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < paragraph.length(); ) {
            int cp = paragraph.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == ' ') {
                if (!word.isEmpty()) {
                    tokens.add(word.toString());
                    word.setLength(0);
                }
                tokens.add(" ");
            } else if (isCjk(cp)) {
                if (!word.isEmpty()) {
                    tokens.add(word.toString());
                    word.setLength(0);
                }
                tokens.add(new String(Character.toChars(cp)));
            } else {
                word.appendCodePoint(cp);
            }
        }
        if (!word.isEmpty()) {
            tokens.add(word.toString());
        }
        return tokens;
    }

    /** 日本語（漢字・かな・CJK記号・全角形）か。 */
    private static boolean isCjk(int cp) {
        Character.UnicodeScript script = Character.UnicodeScript.of(cp);
        return Character.isIdeographic(cp)
                || script == Character.UnicodeScript.HAN
                || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA
                || script == Character.UnicodeScript.BOPOMOFO
                || (cp >= 0x3000 && cp <= 0x303F)   // CJK の記号・句読点
                || (cp >= 0x3040 && cp <= 0x30FF)   // かな
                || (cp >= 0xFF01 && cp <= 0xFF60);  // 全角英数字・記号
    }

    /** 文字列の描画幅（テキスト空間）をグリフの送り幅から求める。 */
    private static double measure(String text, TrueTypeFont font, CmapLookup cmap,
            double scale) throws IOException {
        double width = 0;
        for (int cp : text.codePoints().toArray()) {
            width += font.getAdvanceWidth(cmap.getGlyphId(cp)) * scale;
        }
        return width;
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

    // -------------------------------------------------------------- StrikeOut

    /**
     * 取消し線の appearance（改修）。Acrobat と同じく、各行矩形の左右端を
     * 中央高さで結ぶ直線を、指定色・線幅・不透明度で描く。
     */
    private void generateStrikeout(StrikeoutAnnotation model, PDAnnotation annotation)
            throws IOException {
        Rectangle2D bounds = model.getBounds();
        PDAppearanceStream form = createForm(annotation,
                (float) bounds.getWidth(), (float) bounds.getHeight());
        Color color = model.getColor();
        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            applyOpacity(form, cs, model.getOpacity());
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            cs.setLineWidth(Math.max(0.3f, model.getStrokeWidth()));
            for (Rectangle2D q : model.getQuads()) {
                float y = (float) ((q.getMinY() + q.getMaxY()) / 2 - bounds.getMinY());
                cs.moveTo((float) (q.getMinX() - bounds.getMinX()), y);
                cs.lineTo((float) (q.getMaxX() - bounds.getMinX()), y);
            }
            cs.stroke();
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
        // 改修: Acrobat のハイライト色ペン（Multiply 合成）だった Ink は、
        // 編集して appearance を再生成しても同じ合成モードを保つ。
        // これを失うと、保存後の Acrobat 表示で下の文字が隠れてしまう。
        if (model.isMultiplyBlend()) {
            gs.setBlendMode(org.apache.pdfbox.pdmodel.graphics.blend.BlendMode.MULTIPLY);
        }
        COSName gsName = form.getResources().add(gs);

        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            // 改修: gs 演算子の直後に続くオペランドが "gs" に連結されて
            // 未知の演算子（gs0.5 等）にならないよう、末尾に改行を置く。
            cs.appendRawCommands("/" + gsName.getName() + " gs\n");
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            cs.setLineWidth(Math.max(0.3f, model.getStrokeWidth()));
            // Acrobat が生成する Ink の appearance（1 J 1 j）に合わせ、線端と
            // 結合を丸くする。画面表示（InkNode のベクター描画）とも一致する。
            cs.setLineCapStyle(1);
            cs.setLineJoinStyle(1);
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
            cs.setLineWidth(LineAnnotation.effectiveStrokeWidth(model.getStrokeWidth()));
            Point2D start = local(model.getStart(), bounds);
            Point2D end = local(model.getEnd(), bounds);
            // 本体線は矢印の場合はパス先端までに短縮し、矢じりからはみ出さないようにする
            Point2D lineStart = trimToward(end, start,
                    LineAnnotation.lineTrim(model.getStartEnding(), model.getStrokeWidth()));
            Point2D lineEnd = trimToward(start, end,
                    LineAnnotation.lineTrim(model.getEndEnding(), model.getStrokeWidth()));
            cs.moveTo((float) lineStart.getX(), (float) lineStart.getY());
            cs.lineTo((float) lineEnd.getX(), (float) lineEnd.getY());
            cs.stroke();
            drawEnding(cs, color, model.getStartEnding(), end, start,
                    model.getStrokeWidth());
            drawEnding(cs, color, model.getEndEnding(), start, end,
                    model.getStrokeWidth());
        }
    }

    /** 線端のエンディング（Acrobat の形状）を描く。from は線のもう一方の端。 */
    private void drawEnding(PDPageContentStream cs, Color color, LineEnding ending,
            Point2D from, Point2D tip, float strokeWidth) throws IOException {
        if (ending.isNone()) {
            return;
        }
        float r = (float) color.getRed();
        float g = (float) color.getGreen();
        float b = (float) color.getBlue();
        cs.setNonStrokingColor(r, g, b);
        cs.setStrokingColor(r, g, b);
        switch (ending) {
            case CLOSED_ARROW -> {
                LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(
                        from, tip, strokeWidth);
                cs.moveTo((float) head.left().getX(), (float) head.left().getY());
                cs.lineTo((float) head.tip().getX(), (float) head.tip().getY());
                cs.lineTo((float) head.right().getX(), (float) head.right().getY());
                cs.closeAndFillAndStroke();
            }
            case OPEN_ARROW -> {
                LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(
                        from, tip, strokeWidth);
                cs.moveTo((float) head.left().getX(), (float) head.left().getY());
                cs.lineTo((float) head.tip().getX(), (float) head.tip().getY());
                cs.lineTo((float) head.right().getX(), (float) head.right().getY());
                cs.stroke();
            }
            case SQUARE -> {
                double radius = LineAnnotation.endingRadius(strokeWidth);
                cs.addRect((float) (tip.getX() - radius), (float) (tip.getY() - radius),
                        (float) (radius * 2), (float) (radius * 2));
                cs.fillAndStroke();
            }
            case CIRCLE -> {
                double radius = LineAnnotation.endingRadius(strokeWidth);
                drawCircle(cs, tip, radius);
                cs.fillAndStroke();
            }
            case DIAMOND -> {
                double radius = LineAnnotation.endingRadius(strokeWidth);
                cs.moveTo((float) tip.getX(), (float) (tip.getY() + radius));
                cs.lineTo((float) (tip.getX() + radius), (float) tip.getY());
                cs.lineTo((float) tip.getX(), (float) (tip.getY() - radius));
                cs.lineTo((float) (tip.getX() - radius), (float) tip.getY());
                cs.closePath();
                cs.fillAndStroke();
            }
            case BUTT -> {
                Point2D[] ends = LineAnnotation.buttEndpoints(from, tip, strokeWidth);
                cs.moveTo((float) ends[0].getX(), (float) ends[0].getY());
                cs.lineTo((float) ends[1].getX(), (float) ends[1].getY());
                cs.stroke();
            }
            default -> {
            }
        }
    }

    /** 線端を from 方向へ trim だけ短縮した点を返す（長さの半分まで）。 */
    private static Point2D trimToward(Point2D from, Point2D tip, double trim) {
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length <= 0 || trim <= 0) {
            return tip;
        }
        double applied = Math.min(trim, length / 2);
        return tip.add(back.multiply(applied / length));
    }

    /** 円（4つの3次ベジェ）のパスを作る。 */
    private static void drawCircle(PDPageContentStream cs, Point2D center, double radius)
            throws IOException {
        double k = radius * 0.551915;
        cs.moveTo((float) (center.getX() + radius), (float) center.getY());
        cs.curveTo((float) (center.getX() + radius), (float) (center.getY() + k),
                (float) (center.getX() + k), (float) (center.getY() + radius),
                (float) center.getX(), (float) (center.getY() + radius));
        cs.curveTo((float) (center.getX() - k), (float) (center.getY() + radius),
                (float) (center.getX() - radius), (float) (center.getY() + k),
                (float) (center.getX() - radius), (float) center.getY());
        cs.curveTo((float) (center.getX() - radius), (float) (center.getY() - k),
                (float) (center.getX() - k), (float) (center.getY() - radius),
                (float) center.getX(), (float) (center.getY() - radius));
        cs.curveTo((float) (center.getX() + k), (float) (center.getY() - radius),
                (float) (center.getX() + radius), (float) (center.getY() - k),
                (float) (center.getX() + radius), (float) center.getY());
        cs.closePath();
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
        Color fill = model.getFillColor();
        // 改修: Acrobat Reader の Circle と同じく /Rect から 1pt 内側に楕円を描き、
        // /IC（塗りつぶし色）があれば塗りつぶしてから枠線を描く（演算子 b）。
        float inset = (float) CircleAnnotation.appearanceInset(w, h);
        float rx = Math.max(0.01f, w / 2 - inset);
        float ry = Math.max(0.01f, h / 2 - inset);
        try (PDPageContentStream cs = new PDPageContentStream(document, form)) {
            applyOpacity(form, cs, model.getOpacity());
            cs.setStrokingColor((float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue());
            // 改修: 他ツール製の細い線幅（Acrobat の 0.2 等）を太らせない
            cs.setLineWidth(Math.max(0.1f, model.getStrokeWidth()));
            if (fill != null) {
                cs.setNonStrokingColor((float) fill.getRed(), (float) fill.getGreen(),
                        (float) fill.getBlue());
            }
            drawEllipse(cs, w / 2, h / 2, rx, ry);
            if (fill != null) {
                cs.closeAndFillAndStroke();
            } else {
                cs.stroke();
            }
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
