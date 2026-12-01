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

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationInk;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLine;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;

import com.ppap2.model.LineEnding;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;

import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;

/**
 * PDF内の annotation をメモリモデルへ読み込む。
 *
 * <p>対応8種（Text/FreeText/Highlight/StrikeOut/Ink/Line/Square/Circle）は
 * モデル化し、Popup は温存リストへ、その他は {@link UnsupportedAnnotation}
 * （表示のみ）としてモデル化する。未編集の annotation は保存時に元の
 * PDAnnotation が温存される。</p>
 */
public final class PdfAnnotationReader {

    /** コメント状態・メモ属性・手書き不透明度の保存に使うカスタムキー。 */
    static final COSName KEY_STATUS = COSName.getPDFName("PPAP2Status");
    static final COSName KEY_FONT = COSName.getPDFName("PPAP2Font");
    static final COSName KEY_ROT = COSName.getPDFName("PPAP2Rot");
    static final COSName KEY_OPACITY = COSName.getPDFName("PPAP2Opacity");
    static final COSName KEY_BORDER_STYLE = COSName.getPDFName("PPAP2Border");
    /** テキストメモの行間（行の高さ＝フォントサイズ×倍率。改修）。 */
    static final COSName KEY_LINE_SPACING = COSName.getPDFName("PPAP2Line");
    /** 塗りつぶしの不透明度（PDF標準キー /ca）。Acrobatは「塗りつぶし無し」を ≒0 で書く。 */
    static final COSName KEY_FILL_OPACITY = COSName.getPDFName("ca");

    /**
     * 塗りつぶし不透明度がこの値未満なら「塗りつぶし無し」とみなす。
     * Acrobat は「塗りつぶし無し」のテキストボックスに /IC（色）と /ca=3/255≈0.0118
     * を書く（見た目上は完全に透明）。 PPAP2 の保存で /IC を書くときは /ca=1 を
     * 書くため、PPAP2 製の塗りつぶしが誤って消えることはない。
     */
    private static final float NO_FILL_OPACITY_THRESHOLD = 0.05f;

    /** 文書内の全ページの annotation をモデル化する。 */
    public void read(PdfDocument doc) throws IOException {
        for (PdfPage page : doc.getPages()) {
            readPage(page);
        }
    }

    /** 指定ページのみ annotation をモデル化する（PDF結合・他PDF挿入で追加されたページ用）。 */
    public void readPages(List<PdfPage> pages) throws IOException {
        for (PdfPage page : pages) {
            readPage(page);
        }
    }

    private void readPage(PdfPage page) throws IOException {
        for (PDAnnotation annotation : page.getPdPage().getAnnotations()) {
            PdfAnnotationObject model = map(annotation);
            if (model == null) {
                // モデル化対象外（Popup等）は温存リストへ
                page.getPreservedAnnotations().add(annotation);
            } else {
                page.getAnnotations().add(model);
            }
        }
    }

    private PdfAnnotationObject map(PDAnnotation a) throws IOException {
        String subtype = a.getSubtype();
        PdfAnnotationObject model;
        if (subtype == null) {
            model = new UnsupportedAnnotation(a, "Unknown", toBounds(a.getRectangle()),
                    colorOf(a, Color.GRAY));
        } else {
            model = switch (subtype) {
                case "Text" -> readComment(a);
                case "FreeText" -> readTextMemo(a);
                case "Highlight" -> readHighlight(a);
                case "StrikeOut" -> readStrikeout(a);
                case "Ink" -> readInk(a);
                case "Line" -> readLine(a);
                case "Square" -> readSquare(a);
                case "Circle" -> readCircle(a);
                case "Popup" -> null;
                case "Stamp" -> readStamp(a);
                default -> new UnsupportedAnnotation(a, subtype, toBounds(a.getRectangle()),
                        colorOf(a, Color.GRAY));
            };
        }
        // 作成者名（/T）をモデルへ読み込む（改修）
        if (model != null) {
            model.initAuthor(orEmpty(a.getCOSObject().getString(COSName.T)));
        }
        return model;
    }

    // ----------------------------------------------------------------- Text

    private CommentAnnotation readComment(PDAnnotation a) {
        PDAnnotationMarkup markup = (PDAnnotationMarkup) a;
        LocalDateTime createdAt = markup.getCreationDate() == null
                ? LocalDateTime.now()
                : CommentAnnotation.fromCalendar(markup.getCreationDate());
        String status = a.getCOSObject().getString(KEY_STATUS);
        return new CommentAnnotation(a, toBounds(a.getRectangle()),
                colorOf(a, CommentAnnotation.DEFAULT_COLOR),
                orEmpty(a.getContents()),
                orEmpty(markup.getTitlePopup()),
                createdAt,
                "resolved".equals(status) ? CommentStatus.RESOLVED : CommentStatus.OPEN);
    }

    // -------------------------------------------------------------- FreeText

    private TextMemoAnnotation readTextMemo(PDAnnotation a) {
        String family = a.getCOSObject().getString(KEY_FONT);
        if (!TextMemoAnnotation.FONT_MINCHO.equals(family)) {
            family = TextMemoAnnotation.FONT_GOTHIC;
        }
        int rotation = a.getCOSObject().getInt(KEY_ROT, 0);
        // 改修: テキストの色は /DA から読む。境界線の色 /C はテキスト色と別管理のため、
        // /C はテキスト色として使わない。他ツール製（/DA に色が無い場合）は /C、
        // 無ければ既定色。
        // 改修: 境界線の色は /C、塗りつぶしの色は /IC、不透明度は /CA から読む
        // （キーが無い場合は境界線・塗りつぶしなし・不透明度1）。
        double opacity = a.getCOSObject().getFloat(COSName.CA, 1f);
        Color borderColor = colorFromDict(a, COSName.C);
        // 改修: 他ツール（Acrobat等）は「境界線無し」を /BS << /W 0 >>（境界線幅0）で
        // 表す。その場合も色があっても境界線は描かない（カラーなしとして読み込む）。
        if (borderColor != null && borderWidthIsZero(a)) {
            borderColor = null;
        }
        // 改修: 境界線スタイルはカスタムキーから読む。キーが無い旧ファイルは
        // 境界線色があれば実線（旧既定）として復元し、見た目を変えない。
        TextMemoAnnotation.BorderStyle borderStyle =
                TextMemoAnnotation.BorderStyle.of(a.getCOSObject().getString(KEY_BORDER_STYLE));
        if (a.getCOSObject().getString(KEY_BORDER_STYLE) == null
                && borderColor != null) {
            borderStyle = TextMemoAnnotation.BorderStyle.SOLID;
        }
        float lineSpacing = a.getCOSObject().getFloat(KEY_LINE_SPACING,
                (float) TextMemoAnnotation.DEFAULT_LINE_SPACING);
        return new TextMemoAnnotation(a, toBounds(a.getRectangle()),
                textColorFromDa(a, colorOf(a, TextMemoAnnotation.DEFAULT_COLOR)),
                orEmpty(a.getContents()),
                family,
                fontSizeFromDa(a),
                rotation,
                opacity <= 0 ? 1.0 : Math.min(1, opacity),
                fillColorOf(a),
                borderColor,
                borderStyle,
                lineSpacing);
    }

    /** /BS（境界線スタイル辞書）の /W が 0（境界線を描かない）か。/BS 無き場合は false。 */
    private static boolean borderWidthIsZero(PDAnnotation a) {
        if (a.getCOSObject().getDictionaryObject(COSName.BS)
                instanceof COSDictionary bs) {
            // /W が無い場合のPDF規定値は 1（境界線あり）
            return bs.getFloat(COSName.getPDFName("W"), 1f) == 0f;
        }
        return false;
    }

    /**
     * 塗りつぶし色（/IC）を読む。他ツール（Acrobat等）は「塗りつぶし無し」を
     * /ca（塗りつぶし不透明度）≒0 と /IC の組で表すため、その場合はカラーなし
     * （null）として読み込む（改修: 読み込んだPDFのテキストオブジェクトの
     * 見えない塗りつぶしを描かない）。
     */
    private static Color fillColorOf(PDAnnotation a) {
        Color fill = colorFromDict(a, COSName.IC);
        if (fill == null) {
            return null;
        }
        float fillOpacity = a.getCOSObject().getFloat(KEY_FILL_OPACITY, 1f);
        return fillOpacity < NO_FILL_OPACITY_THRESHOLD ? null : fill;
    }

    /** annotation 辞書の RGB 色配列（/C・/IC）をJavaFX Colorへ。無ければ null。 */
    private static Color colorFromDict(PDAnnotation a, COSName key) {
        COSBase base = a.getCOSObject().getDictionaryObject(key);
        if (base instanceof org.apache.pdfbox.cos.COSArray arr
                && arr.size() >= 3
                && arr.getObject(0) instanceof org.apache.pdfbox.cos.COSNumber r
                && arr.getObject(1) instanceof org.apache.pdfbox.cos.COSNumber g
                && arr.getObject(2) instanceof org.apache.pdfbox.cos.COSNumber b) {
            return Color.rgb(
                    (int) Math.round(clamp01(r.floatValue()) * 255),
                    (int) Math.round(clamp01(g.floatValue()) * 255),
                    (int) Math.round(clamp01(b.floatValue()) * 255));
        }
        return null;
    }

    /**
     * DA文字列からテキストの色を取り出す。
     * "r g b rg"（RGB）・"g"（グレー）・"c m y k k"（CMYK）に対応する。
     * 色演算子が無い・値が不正な場合は代替色を返す。
     */
    private static Color textColorFromDa(PDAnnotation a, Color fallback) {
        String da = a.getCOSObject().getString(COSName.DA);
        if (da == null) {
            return fallback;
        }
        String[] tokens = da.split("[\\s\\[\\]()/]+");
        try {
            for (int i = 1; i < tokens.length; i++) {
                switch (tokens[i]) {
                    case "rg" -> {
                        return Color.rgb(
                                (int) Math.round(clamp01(Float.parseFloat(tokens[i - 3])) * 255),
                                (int) Math.round(clamp01(Float.parseFloat(tokens[i - 2])) * 255),
                                (int) Math.round(clamp01(Float.parseFloat(tokens[i - 1])) * 255));
                    }
                    case "g" -> {
                        int gray = (int) Math.round(
                                clamp01(Float.parseFloat(tokens[i - 1])) * 255);
                        return Color.rgb(gray, gray, gray);
                    }
                    case "k" -> {
                        float c = (float) clamp01(Float.parseFloat(tokens[i - 4]));
                        float m = (float) clamp01(Float.parseFloat(tokens[i - 3]));
                        float y = (float) clamp01(Float.parseFloat(tokens[i - 2]));
                        float kk = (float) clamp01(Float.parseFloat(tokens[i - 1]));
                        return Color.rgb(
                                (int) Math.round(255 * (1 - Math.min(1, c + kk))),
                                (int) Math.round(255 * (1 - Math.min(1, m + kk))),
                                (int) Math.round(255 * (1 - Math.min(1, y + kk))));
                    }
                    default -> {
                    }
                }
            }
        } catch (RuntimeException ignore) {
            // 値が数値でないDA（色を持たない）→ 代替色
        }
        return fallback;
    }

    /** DA文字列 "/Helv 12 Tf 1 0 0 rg"（旧: "/F1 12 Tf ..."）からフォントサイズを取り出す。 */
    private static float fontSizeFromDa(PDAnnotation a) {
        String da = a.getCOSObject().getString(COSName.DA);
        if (da != null) {
            String[] tokens = da.split("\\s+");
            for (int i = 0; i < tokens.length - 1; i++) {
                if ("Tf".equals(tokens[i + 1])) {
                    try {
                        return Float.parseFloat(tokens[i]);
                    } catch (NumberFormatException ignore) {
                        return 12f;
                    }
                }
            }
        }
        return 12f;
    }

    // -------------------------------------------------------------- Highlight

    private HighlightAnnotation readHighlight(PDAnnotation a) {
        PDAnnotationTextMarkup markup = (PDAnnotationTextMarkup) a;
        // 改修: Acrobat等のハイライトは /CA（annotationの不透明度）で半透明にし、
        // 描画時に Multiply 合成する。PPAP2 側も同じ見た目になるよう /CA を
        // 色の不透明度として保持する（/C が無い場合は代替色の不透明度をそのまま使う）。
        // /CA が無い旧PPAP2製ファイルは appearance の ExtGState から読み取る。
        Color color = colorOf(a, null);
        if (color == null) {
            color = HighlightAnnotation.OTHER_TOOL_COLOR;
        } else {
            color = Color.color(color.getRed(), color.getGreen(), color.getBlue(),
                    highlightOpacityOf(a));
        }
        HighlightAnnotation highlight = new HighlightAnnotation(a, color, quadsOf(markup));
        highlight.initPopupNote(orEmpty(a.getContents()));
        return highlight;
    }

    // -------------------------------------------------------------- StrikeOut

    /**
     * 取消し線（Subtype=StrikeOut・改修）。テキストマークアップとして QuadPoints を
     * 行矩形群で保持し、選択・色変更・削除を可能にする。
     */
    private StrikeoutAnnotation readStrikeout(PDAnnotation a) {
        PDAnnotationTextMarkup markup = (PDAnnotationTextMarkup) a;
        StrikeoutAnnotation strikeout = new StrikeoutAnnotation(a,
                colorOf(a, StrikeoutAnnotation.DEFAULT_COLOR),
                drawnStrokeWidthOf(a), opacityOf(a), quadsOf(markup));
        strikeout.initPopupNote(orEmpty(a.getContents()));
        return strikeout;
    }

    /**
     * テキストマークアップの QuadPoints を矩形群へ変換する。
     * 仕様19通り [xUL yUL xUR yUR xLL yLL xLR yLR]（4点1組）。
     */
    private static List<Rectangle2D> quadsOf(PDAnnotationTextMarkup markup) {
        List<Rectangle2D> quads = new ArrayList<>();
        float[] quadPoints = markup.getQuadPoints();
        if (quadPoints != null) {
            for (int i = 0; i + 7 < quadPoints.length; i += 8) {
                double minX = Math.min(Math.min(quadPoints[i], quadPoints[i + 4]),
                        Math.min(quadPoints[i + 2], quadPoints[i + 6]));
                double maxX = Math.max(Math.max(quadPoints[i], quadPoints[i + 4]),
                        Math.max(quadPoints[i + 2], quadPoints[i + 6]));
                double minY = Math.min(Math.min(quadPoints[i + 1], quadPoints[i + 5]),
                        Math.min(quadPoints[i + 3], quadPoints[i + 7]));
                double maxY = Math.max(Math.max(quadPoints[i + 1], quadPoints[i + 5]),
                        Math.max(quadPoints[i + 3], quadPoints[i + 7]));
                quads.add(new Rectangle2D(minX, minY, maxX - minX, maxY - minY));
            }
        }
        return quads;
    }

    /**
     * 他ツール製テキストマークアップの、appearance が実際に描く線幅。
     * appearance に正のストローク幅があればそれを優先し、無ければ /BS /W、
     * それも無ければ PDF 既定の 1pt を使う。
     */
    private static float drawnStrokeWidthOf(PDAnnotation a) {
        Float drawn = UnsupportedAppearanceRenderer.appearanceStrokeWidth(a);
        if (drawn != null) {
            return drawn;
        }
        COSBase bsBase = a.getCOSObject().getDictionaryObject(COSName.BS);
        if (bsBase instanceof COSDictionary bs) {
            float width = new PDBorderStyleDictionary(bs).getWidth();
            if (width > 0) {
                return width;
            }
        }
        COSArray border = a.getBorder();
        if (border != null && border.getObject(0) instanceof COSNumber w && w.floatValue() > 0) {
            return w.floatValue();
        }
        return StrikeoutAnnotation.DEFAULT_STROKE_WIDTH;
    }

    /**
     * ハイライトの不透明度（改修）。PDF標準キー /CA を優先し、無ければ
     * appearance の ExtGState に設定された alpha（ca/CA）を使う。
     * どちらも無ければ 1（完全不透明）。
     */
    private static double highlightOpacityOf(PDAnnotation a) {
        float ca = a.getCOSObject().getFloat(COSName.CA, -1f);
        if (ca >= 0) {
            return Math.max(0, Math.min(1, ca));
        }
        Double appearanceAlpha = appearanceAlphaOf(a);
        return appearanceAlpha != null ? appearanceAlpha : 1.0;
    }

    /** appearance の ExtGState から半透明の alpha（ca/CA）を取り出す。 */
    private static Double appearanceAlphaOf(PDAnnotation a) {
        PDAppearanceDictionary appearance = a.getAppearance();
        if (appearance == null || appearance.getNormalAppearance() == null
                || !appearance.getNormalAppearance().isStream()) {
            return null;
        }
        PDResources resources = appearance.getNormalAppearance()
                .getAppearanceStream().getResources();
        if (resources == null) {
            return null;
        }
        for (COSName name : resources.getExtGStateNames()) {
            PDExtendedGraphicsState state = resources.getExtGState(name);
            if (state == null) {
                continue;
            }
            Float alpha = state.getNonStrokingAlphaConstant();
            if (alpha == null) {
                alpha = state.getStrokingAlphaConstant();
            }
            if (alpha != null && alpha > 0 && alpha < 1) {
                return alpha.doubleValue();
            }
        }
        return null;
    }

    // -------------------------------------------------------------------- Ink

    private InkAnnotation readInk(PDAnnotation a) {
        PDAnnotationInk ink = (PDAnnotationInk) a;
        List<InkStroke> strokes = new ArrayList<>();
        float[][] inkList = ink.getInkList();
        if (inkList != null) {
            for (float[] raw : inkList) {
                InkStroke stroke = new InkStroke();
                for (int i = 0; i + 1 < raw.length; i += 2) {
                    stroke.addPoint(new InkPoint(raw[i], raw[i + 1], 0.5));
                }
                strokes.add(stroke);
            }
        }
        float width = inkStrokeWidthOf(a);
        float opacity = opacityOf(a);
        InkAnnotation model = new InkAnnotation(a, colorOf(a, Color.RED), width, opacity, strokes);
        // 改修: Acrobat のハイライト色ペンは appearance を Multiply 合成で描く。
        // 表示・保存（appearance 再生成）でも同じ合成になるよう読み込む。
        model.initMultiplyBlend(UnsupportedAppearanceRenderer.appearanceBlendMode(a)
                == javafx.scene.effect.BlendMode.MULTIPLY);
        return model;
    }

    /**
     * Ink の実際の描画線幅を求める（改修: 他のツール製インクを編集しても太くしない）。
     *
     * <p>/BS /W は他ツールでは外観の描画幅と一致しないことがある。
     * Acrobat のハイライト色ペンは、外観が塗りつぶしポリゴンで、/BS /W が
     * 描画幅の2倍になっている（例: /W 12 のハイライトは実幅6pt）。
     * そのため、外観に正のストローク幅があればそれを優先し、無い場合は
     * Multiply 合成（ハイライト）に限り /W の半分を使う。</p>
     */
    private static float inkStrokeWidthOf(PDAnnotation a) {
        float borderWidth = borderWidthOf(a);
        Float drawnWidth = UnsupportedAppearanceRenderer.appearanceStrokeWidth(a);
        if (drawnWidth != null) {
            return drawnWidth;
        }
        boolean highlight = UnsupportedAppearanceRenderer.appearanceBlendMode(a)
                == javafx.scene.effect.BlendMode.MULTIPLY;
        if (highlight && borderWidth > 0) {
            return borderWidth / 2f;
        }
        return borderWidth;
    }

    // ------------------------------------------------------------------- Line

    private LineAnnotation readLine(PDAnnotation a) {
        PDAnnotationLine line = (PDAnnotationLine) a;
        float[] pts = line.getLine();
        Point2D start = pts != null && pts.length >= 4
                ? new Point2D(pts[0], pts[1]) : new Point2D(0, 0);
        Point2D end = pts != null && pts.length >= 4
                ? new Point2D(pts[2], pts[3]) : new Point2D(0, 0);
        LineAnnotation result = new LineAnnotation(a, start, end, colorOf(a, Color.RED),
                borderWidthOf(a),
                LineEnding.ofPdf(line.getStartPointEndingStyle()),
                LineEnding.ofPdf(line.getEndPointEndingStyle()), opacityOf(a));
        result.initPopupNote(orEmpty(a.getContents()));
        return result;
    }

    // ---------------------------------------------------------- Square/Circle

    private SquareAnnotation readSquare(PDAnnotation a) {
        SquareAnnotation square = new SquareAnnotation(a, toBounds(a.getRectangle()),
                colorOf(a, Color.RED), borderWidthOf(a), opacityOf(a));
        square.initPopupNote(orEmpty(a.getContents()));
        return square;
    }

    private CircleAnnotation readCircle(PDAnnotation a) {
        CircleAnnotation circle = new CircleAnnotation(a, toBounds(a.getRectangle()),
                colorOf(a, Color.RED), borderWidthOf(a), opacityOf(a));
        circle.initPopupNote(orEmpty(a.getContents()));
        return circle;
    }

    // ----------------------------------------------------------------- Stamp

    /**
     * Stamp（仕様22）。/NM が自アプリマーカーなら画像注釈として編集可。
     * 他ツール製は未対応扱い（仕様9: 温存・表示のみ）。
     * 画像が取り出せない場合は null（温存リストへ）。
     */
    private PdfAnnotationObject readStamp(PDAnnotation a) throws IOException {
        String nm = a.getCOSObject().getString(COSName.NM);
        if (nm == null || !nm.startsWith(ImageAnnotation.NM_PREFIX)) {
            return new UnsupportedAnnotation(a, "Stamp", toBounds(a.getRectangle()),
                    colorOf(a, Color.GRAY));
        }
        PDAppearanceDictionary appearance = a.getAppearance();
        if (appearance == null) {
            return null;
        }
        var normalEntry = appearance.getNormalAppearance();
        if (normalEntry == null || !normalEntry.isStream()) {
            return null;
        }
        PDAppearanceStream normal = normalEntry.getAppearanceStream();
        if (normal == null) {
            return null;
        }
        PDResources resources = normal.getResources();
        if (resources != null) {
            for (COSName name : resources.getXObjectNames()) {
                PDXObject xobject = resources.getXObject(name);
                if (xobject instanceof PDImageXObject image) {
                    String suffix = image.getSuffix();
                    String format = "jpg".equalsIgnoreCase(suffix) ? "jpeg" : "png";
                    Image fxImage = SwingFXUtils.toFXImage(image.getImage(), null);
                    int rotation = a.getCOSObject().getInt(KEY_ROT, 0);
                    return new ImageAnnotation(a, toBounds(a.getRectangle()),
                            fxImage, format, rotation);
                }
            }
        }
        return null;
    }

    // ----------------------------------------------------------------- common

    private static float borderWidthOf(PDAnnotation a) {
        // /BS 辞書の W、無ければ /Border 配列 [w h d] の先頭要素を線幅として扱う
        COSBase bsBase = a.getCOSObject().getDictionaryObject(COSName.BS);
        if (bsBase instanceof COSDictionary bs) {
            float width = new PDBorderStyleDictionary(bs).getWidth();
            if (width > 0) {
                return width;
            }
        }
        COSArray border = a.getBorder();
        if (border != null && border.getObject(0) instanceof COSNumber w && w.floatValue() > 0) {
            return w.floatValue();
        }
        return 2f;
    }

    /**
     * 不透明度を読む。他ツールが書くPDF標準キー /CA（annotation辞書のconstant opacity）を
     * 優先し、無ければ旧バージョンの /PPAP2Opacity を使う（既存PPAP2ファイル互換）。
     */
    private static float opacityOf(PDAnnotation a) {
        COSDictionary dict = a.getCOSObject();
        float ca = dict.getFloat(COSName.CA, -1f);
        if (ca >= 0) {
            return Math.max(0.05f, Math.min(1f, ca));
        }
        return dict.getFloat(KEY_OPACITY, 1f);
    }

    private static Rectangle2D toBounds(PDRectangle rect) {
        if (rect == null) {
            return new Rectangle2D(0, 0, 10, 10);
        }
        return new Rectangle2D(rect.getLowerLeftX(), rect.getLowerLeftY(),
                rect.getWidth(), rect.getHeight());
    }

    /** /C 色をJavaFX Colorへ。無い場合は代替色（その場合dirtyにはならない）。 */
    private static Color colorOf(PDAnnotation a, Color fallback) {
        PDColor color = a.getColor();
        if (color == null || color.getComponents() == null
                || color.getComponents().length < 3) {
            return fallback;
        }
        float[] c = color.getComponents();
        return Color.rgb(
                (int) Math.round(clamp01(c[0]) * 255),
                (int) Math.round(clamp01(c[1]) * 255),
                (int) Math.round(clamp01(c[2]) * 255));
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
