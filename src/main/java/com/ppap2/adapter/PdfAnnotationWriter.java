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
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationCircle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationHighlight;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationInk;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLine;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationStrikeout;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;

import com.ppap2.model.LineEnding;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.ShapeAnnotation;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 保存時にメモリモデルの annotation を PDDocument へ反映する。
 *
 * <p>ポリシー：未編集（dirty=false）の annotation は元の PDAnnotation を一切変更しない。
 * dirty のみ内容を更新して appearance を再生成する。新規は作成して /Annots へ追加する。
 * モデルから削除済み（参照されなくなった）ものだけを /Annots から取り除く。
 * Popup などモデル化対象外はページの温存リストにより保持される。</p>
 */
public final class PdfAnnotationWriter {

    private final AppearanceStreamGenerator appearanceGenerator;

    public PdfAnnotationWriter(PDDocument pdDocument) {
        this.appearanceGenerator = new AppearanceStreamGenerator(pdDocument);
    }

    /** 保存前に呼び、全ページのモデル変更を PDDocument へ反映する。 */
    public void apply(PdfDocument doc) throws IOException {
        try {
            for (PdfPage page : doc.getPages()) {
                applyPage(page);
            }
        } finally {
            appearanceGenerator.close();
        }
    }

    private void applyPage(PdfPage page) throws IOException {
        COSArray annots = annotsArrayOf(page.getPdPage());
        Set<COSDictionary> keep = Collections.newSetFromMap(new IdentityHashMap<>());

        for (PDAnnotation preserved : page.getPreservedAnnotations()) {
            keep.add(preserved.getCOSObject());
        }

        for (PdfAnnotationObject model : page.getAnnotations()) {
            PDAnnotation target = model.getOriginal().orElse(null);
            if (target == null) {
                target = createAnnotation(model);
                annots.add(target.getCOSObject());
                model.setOriginal(target);
                populate(target, model);
            } else if (model.isDirty() || needsAppearanceRefresh(model)) {
                populate(target, model);
            }
            keep.add(target.getCOSObject());
        }

        // モデルから削除された annotation を /Annots から除去する
        for (int i = annots.size() - 1; i >= 0; i--) {
            COSBase el = annots.getObject(i);
            if (!(el instanceof COSDictionary dict) || !keep.contains(dict)) {
                annots.remove(i);
            }
        }
        // モデル順に /Annots を並べ直す（「前面へ移動」「後面へ移動」を保存へ反映・改修）
        reorderAnnots(page);
    }

    /** ページの /Annots をモデルの順序（末尾が最前面）に合わせて並べ直す（改修）。 */
    private void reorderAnnots(PdfPage page) {
        COSArray ordered = new COSArray();
        for (PdfAnnotationObject model : page.getAnnotations()) {
            model.getOriginal().ifPresent(a -> ordered.add(a.getCOSObject()));
        }
        // Popup などモデル化対象外の annotation は末尾に温存する
        for (PDAnnotation preserved : page.getPreservedAnnotations()) {
            ordered.add(preserved.getCOSObject());
        }
        page.getPdPage().getCOSObject().setItem(COSName.ANNOTS, ordered);
    }

    /**
     * PPAP2 製のテキストメモで、appearance に埋め込みフォントが残っているものは
     * 未編集でも再生成する（旧バージョンが保存したメモをアウトライン方式へ修復する）。
     * 既にアウトライン化済み（フォントリソース無し）のメモや他ツール製 FreeText は温存する。
     */
    private static boolean needsAppearanceRefresh(PdfAnnotationObject model) {
        if (model instanceof LineAnnotation line) {
            return needsArrowBoundsRefresh(line);
        }
        if (!(model instanceof TextMemoAnnotation)) {
            return false;
        }
        return model.getOriginal().map(a -> {
            COSDictionary dict = a.getCOSObject();
            boolean ppap2Authored = dict.getString(PdfAnnotationReader.KEY_FONT) != null
                    || dict.containsKey(PdfAnnotationReader.KEY_ROT)
                    || dict.containsKey(PdfAnnotationReader.KEY_LINE_SPACING);
            if (!ppap2Authored) {
                return false;
            }
            // 改修: 旧 PPAP2 のテキストメモ（/DS なし）は、Acrobat で移動したときに
            // 色・スタイルが失われるため、未編集でも Acrobat 互換の色の持ち方へ再生成する
            if (dict.getString(COSName.DS) == null) {
                return true;
            }
            return hasFontResources(a.getAppearance());
        }).orElse(false);
    }

    /**
     * 旧バージョンが保存した矢印（矢じりが BBox からはみ出す旧矩形、または
     * Acrobat 形状対応前の旧形状）を保存時に再生成する（改修）。
     * 旧バージョン固有の外接矩形を持つ場合だけ対象とし、他ツール製の矢印は変更しない。
     */
    private static boolean needsArrowBoundsRefresh(LineAnnotation line) {
        if (line.getStartEnding().isNone() && line.getEndEnding().isNone()) {
            return false;
        }
        return line.getOriginal().map(annotation -> {
            PDRectangle rect = annotation.getRectangle();
            if (rect == null) {
                return false;
            }
            Rectangle2D bounds = new Rectangle2D(
                    rect.getLowerLeftX(), rect.getLowerLeftY(),
                    rect.getWidth(), rect.getHeight());
            return line.isLegacyArrowBounds(bounds) || line.isPreviousArrowBounds(bounds);
        }).orElse(false);
    }

    /** appearance にフォントリソースがあるか（appearance 欠損時は再生成のため true）。 */
    private static boolean hasFontResources(PDAppearanceDictionary appearance) {
        if (appearance == null || appearance.getNormalAppearance() == null) {
            return true;
        }
        if (!appearance.getNormalAppearance().isStream()) {
            return true;
        }
        PDResources resources = appearance.getNormalAppearance()
                .getAppearanceStream().getResources();
        return resources != null && resources.getFontNames().iterator().hasNext();
    }

    private COSArray annotsArrayOf(PDPage pdPage) {
        COSBase annotsBase = pdPage.getCOSObject().getDictionaryObject(COSName.ANNOTS);
        if (annotsBase instanceof COSArray annots) {
            return annots;
        }
        COSArray created = new COSArray();
        pdPage.getCOSObject().setItem(COSName.ANNOTS, created);
        return created;
    }

    /** モデルに対応する新規 PDAnnotation を作成する。 */
    private PDAnnotation createAnnotation(PdfAnnotationObject model) throws IOException {
        return switch (model) {
            case CommentAnnotation a -> {
                PDAnnotationText text = new PDAnnotationText();
                // 改修: Acrobat Reader でコメントアイコン（吹き出し）を表示するため、
                // アイコン（/Name）を「Comment」に設定する。ツールで生成したコメントのみ対象。
                text.setName(PDAnnotationText.NAME_COMMENT);
                yield text;
            }
            case TextMemoAnnotation a -> new PDAnnotationFreeText();
            case HighlightAnnotation a -> new PDAnnotationHighlight();
            case StrikeoutAnnotation a -> new PDAnnotationStrikeout();
            case InkAnnotation a -> new PDAnnotationInk();
            case LineAnnotation a -> new PDAnnotationLine();
            case SquareAnnotation a -> new PDAnnotationSquare();
            case CircleAnnotation a -> new PDAnnotationCircle();
            case ImageAnnotation a -> new PDAnnotationRubberStamp();
            default -> throw new IOException("保存未対応のannotation: " + model.getSubtype());
        };
    }

    /** annotation へモデルの内容を反映し、appearance を再生成する。 */
    private void populate(PDAnnotation target, PdfAnnotationObject model) throws IOException {
        if (model instanceof TextMemoAnnotation memo) {
            // 改修: 折り返した本文が枠に収まるよう高さ（回転90/270度は幅）を広げる。
            // 枠が足りないまま保存すると appearance の BBox で末尾の行が切り落とされ、
            // Acrobat で本文の一部しか表示されない。参照 PDF の Acrobat 製テキスト
            // ボックスと同じく、上（回転180度は下）を固定して内容に合わせる。
            growToFitText(memo);
        }
        Rectangle2D b = model.getBounds();
        target.setRectangle(new PDRectangle((float) b.getMinX(), (float) b.getMinY(),
                (float) b.getWidth(), (float) b.getHeight()));
        target.setPrinted(true);
        switch (model) {
            case CommentAnnotation c -> populateComment(target, c);
            case TextMemoAnnotation memo -> populateTextMemo(target, memo);
            case HighlightAnnotation h -> populateHighlight(target, h);
            case StrikeoutAnnotation s -> populateStrikeout(target, s);
            case InkAnnotation ink -> populateInk(target, ink);
            case LineAnnotation line -> populateLine(target, line);
            case SquareAnnotation s -> {
                setRgbColor(target, s.getColor());
                setBorderWidth(target, s.getStrokeWidth());
                setOpacity(target, s.getOpacity());
            }
            case CircleAnnotation c -> {
                setRgbColor(target, c.getColor());
                setBorderWidth(target, c.getStrokeWidth());
                setOpacity(target, c.getOpacity());
                // 改修: 円の塗りつぶし色を /IC へ保存する（Acrobat の「塗りつぶし色」）
                setInteriorFillColor(target, c.getFillColor());
            }
            case ImageAnnotation image -> populateImage(target, image);
            default -> throw new IOException("保存未対応のannotation: " + model.getSubtype());
        }
        // 改修: ハイライト・取消し線・図形（直線/四角/円）のポップアップノートを
        // /Contents へ保存する
        if (model instanceof HighlightAnnotation || model instanceof StrikeoutAnnotation
                || model instanceof ShapeAnnotation) {
            setPopupNote(target, model);
        }
        // 改修: 作成者名（/T）を保存する
        setAuthor(target, model);
        appearanceGenerator.generate(model, target);
    }

    /** 作成者名を /T へ反映する（空なら削除・改修）。 */
    private static void setAuthor(PDAnnotation target, PdfAnnotationObject model) {
        String author = model.getAuthor();
        if (author == null || author.isBlank()) {
            target.getCOSObject().removeItem(COSName.T);
        } else {
            target.getCOSObject().setString(COSName.T, author);
        }
    }

    /** ポップアップノートを /Contents へ反映する（空なら削除・改修）。 */
    private static void setPopupNote(PDAnnotation target, PdfAnnotationObject model) {
        String note = model.getPopupNote();
        if (note == null || note.isBlank()) {
            target.getCOSObject().removeItem(COSName.CONTENTS);
        } else {
            target.setContents(note);
        }
    }

    /**
     * 折り返した本文が収まるようにテキストメモの枠を広げる（改修）。
     * 通常は上端を固定して下へ、回転90/270度は右端を固定して左へ広げる。
     */
    private void growToFitText(TextMemoAnnotation memo) throws IOException {
        double required = appearanceGenerator.requiredLineExtent(memo);
        if (required <= 0) {
            return;
        }
        Rectangle2D b = memo.getBounds();
        int rotation = memo.getRotation();
        boolean sideways = rotation == 90 || rotation == 270;
        double available = sideways ? b.getWidth() : b.getHeight();
        if (required <= available + 0.01) {
            return;
        }
        double extra = required - available;
        Rectangle2D grown = switch (rotation) {
            // 下端（minY）を固定して上へ広げる（180度は行が上へ積まれる）
            case 180 -> new Rectangle2D(b.getMinX(), b.getMinY(),
                    b.getWidth(), required);
            // 右端（maxX）を固定して左へ広げる（90/270度は行が左へ積まれる）
            case 90, 270 -> new Rectangle2D(b.getMinX() - extra, b.getMinY(),
                    required, b.getHeight());
            // 0度（および不明値）は上端（maxY）を固定して下へ広げる
            default -> new Rectangle2D(b.getMinX(), b.getMinY() - extra,
                    b.getWidth(), required);
        };
        memo.setBounds(grown);
    }

    private void populateComment(PDAnnotation target, CommentAnnotation c) throws IOException {
        target.setContents(c.getText());
        PDAnnotationMarkup markup = (PDAnnotationMarkup) target;
        markup.setTitlePopup(c.getAuthor());
        markup.setCreationDate(c.toCalendar());
        // 改修: アイコン種別（/Name）を保存する（Acrobat の「アイコン」プロパティ）
        ((PDAnnotationText) target).setName(c.getIcon().getPdfName());
        COSDictionary dict = target.getCOSObject();
        if (c.getStatus() == CommentStatus.RESOLVED) {
            dict.setString(PdfAnnotationReader.KEY_STATUS, "resolved");
        } else {
            dict.removeItem(PdfAnnotationReader.KEY_STATUS);
        }
        setRgbColor(target, c.getColor());
    }

    private void populateTextMemo(PDAnnotation target, TextMemoAnnotation memo) throws IOException {
        target.setContents(memo.getText());
        COSDictionary dict = target.getCOSObject();
        dict.setString(PdfAnnotationReader.KEY_FONT, memo.getFontFamily());
        dict.setInt(PdfAnnotationReader.KEY_ROT, memo.getRotation());
        // 改修: 行間（行の高さ＝フォントサイズ×倍率）
        dict.setFloat(PdfAnnotationReader.KEY_LINE_SPACING, (float) memo.getLineSpacing());
        // 改修: Acrobat の FreeText は /C を「背景（塗りつぶし）色」、/DA の
        // 最後の非ストローク色を「境界線色」、/DS の color を「テキスト色」として
        // 扱う（移動時の appearance 再生成に使われる）。
        // PPAP2 のモデル（テキスト色・境界線色・塗りつぶし色）をこの表現へ割り当てる。
        Color fill = memo.getFillColor();
        if (fill != null) {
            setRgbColor(target, fill); // /C = 背景色
            COSArray ic = new COSArray();
            ic.add(new COSFloat((float) fill.getRed()));
            ic.add(new COSFloat((float) fill.getGreen()));
            ic.add(new COSFloat((float) fill.getBlue()));
            dict.setItem(COSName.IC, ic);
            // 改修: 塗りつぶし不透明度は1。Acrobat製の「/IC色+/ca≒0（実質 塗りつぶし無し）」
            // を編集して PPAP2 から色を設定した場合に、読み込み側で消されないように上書きする
            dict.setFloat(PdfAnnotationReader.KEY_FILL_OPACITY, 1f);
        } else {
            dict.removeItem(COSName.C);
            dict.removeItem(COSName.IC);
        }
        // 改修: 境界線スタイル。境界線なしはキーを書かない（旧ファイルと同じ扱い）
        if (memo.getBorderStyle() != TextMemoAnnotation.BorderStyle.NONE) {
            dict.setString(PdfAnnotationReader.KEY_BORDER_STYLE,
                    memo.getBorderStyle().name());
        } else {
            dict.removeItem(PdfAnnotationReader.KEY_BORDER_STYLE);
        }
        // 改修: Acrobat のプロパティ「スタイル」を「境界線なし」にする
        setTextMemoBorderAppearance(target, memo);
        setOpacity(target, memo.getOpacity());
        // 改修: /DA の最後の非ストローク色を境界線色にする（境界線なしはテキスト色）。
        // テキスト色は /DS（color:#RRGGBB）で別に指定する。
        boolean drawsBorder = memo.getBorderColor() != null
                && memo.getBorderStyle() != TextMemoAnnotation.BorderStyle.NONE;
        Color daColor = drawsBorder ? memo.getBorderColor() : memo.getColor();
        String da = "/Helv " + memo.getFontSize() + " Tf "
                + (float) daColor.getRed() + " " + (float) daColor.getGreen() + " "
                + (float) daColor.getBlue() + " rg";
        ((PDAnnotationFreeText) target).setDefaultAppearance(da);
        ((PDAnnotationFreeText) target).setDefaultStyleString(defaultStyleString(memo));
    }

    /**
     * Acrobat が FreeText の appearance を再生成するときに参照する既定スタイル文字列
     * （/DS）を作る（改修）。テキスト色・フォント・サイズ・行揃えを含める。
     */
    private static String defaultStyleString(TextMemoAnnotation memo) {
        Color color = memo.getColor();
        String family = TextMemoAnnotation.FONT_MINCHO.equals(memo.getFontFamily())
                ? "Yu Mincho" : "Yu Gothic";
        return "font-family:'" + family + "'; font-size:" + memo.getFontSize()
                + "pt; font-style:normal; font-weight:normal; text-decoration:none;"
                + " text-align:left; text-valign:top; color:"
                + String.format(java.util.Locale.ROOT, "#%02X%02X%02X",
                        (int) Math.round(color.getRed() * 255),
                        (int) Math.round(color.getGreen() * 255),
                        (int) Math.round(color.getBlue() * 255));
    }

    /**
     * テキストメモの境界線色・境界線スタイルを Acrobat 標準の表現で書き出す（改修）。
     *
     * <p>Acrobat の「テキストボックスのプロパティ」の「スタイル」は /BS を参照し、
     * 「境界線なし」は {@code /BS << /W 0 >>} と {@code /Border [0 0 0]} で表す。
     * 境界線を描く場合は線幅1の /BS に、スタイル（実線=/S、破線=/D）と
     * 破線パターン（/D）を書き、Acrobat のプロパティ表示と再描画を
     * オブジェクトの設定に合わせる。</p>
     */
    private void setTextMemoBorderAppearance(PDAnnotation target,
            TextMemoAnnotation memo) {
        boolean drawsBorder = memo.getBorderColor() != null
                && memo.getBorderStyle() != TextMemoAnnotation.BorderStyle.NONE;
        COSDictionary dict = target.getCOSObject();
        PDBorderStyleDictionary borderStyle = new PDBorderStyleDictionary();
        COSArray border = new COSArray();
        border.add(COSInteger.ZERO);
        border.add(COSInteger.ZERO);
        if (!drawsBorder) {
            // 境界線なし（既定）。/BS が無いと Acrobat は既定の実線とみなすため明示する
            borderStyle.setWidth(0);
            border.add(COSInteger.ZERO);
        } else {
            borderStyle.setWidth(1f);
            border.add(COSInteger.ONE);
            TextMemoAnnotation.BorderStyle style = memo.getBorderStyle();
            if (style == TextMemoAnnotation.BorderStyle.SOLID) {
                borderStyle.setStyle(PDBorderStyleDictionary.STYLE_SOLID);
            } else {
                // 破線・一点鎖線・二点鎖線は標準の破線スタイル＋ダッシュパターンで表す
                borderStyle.setStyle(PDBorderStyleDictionary.STYLE_DASHED);
                COSArray dash = new COSArray();
                for (float length : style.getDashPattern()) {
                    dash.add(new COSFloat(length));
                }
                borderStyle.setDashStyle(dash);
            }
        }
        dict.setItem(COSName.BS, borderStyle);
        target.setBorder(border);
    }

    private void populateHighlight(PDAnnotation target, HighlightAnnotation h) throws IOException {
        setRgbColor(target, h.getColor());
        // 改修: 表示・appearance と同じ不透明度を /CA にも保存する。
        // /CA が無いと再読込時に不透明（Acrobat表示と不一致）になる。
        setOpacity(target, h.getColor().getOpacity());
        ((PDAnnotationTextMarkup) target).setQuadPoints(toQuadPoints(h.getQuads()));
    }

    /** 取消し線（Subtype=StrikeOut・改修）を保存する。 */
    private void populateStrikeout(PDAnnotation target, StrikeoutAnnotation s)
            throws IOException {
        setRgbColor(target, s.getColor());
        setBorderWidth(target, s.getStrokeWidth());
        setOpacity(target, s.getOpacity());
        ((PDAnnotationTextMarkup) target).setQuadPoints(toQuadPoints(s.getQuads()));
    }

    private void populateInk(PDAnnotation target, InkAnnotation ink) throws IOException {
        setRgbColor(target, ink.getColor());
        setBorderWidth(target, ink.getStrokeWidth());
        setOpacity(target, ink.getOpacity());
        float[][] inkList = new float[ink.getStrokes().size()][];
        for (int i = 0; i < ink.getStrokes().size(); i++) {
            InkStroke stroke = ink.getStrokes().get(i);
            float[] pts = new float[stroke.getPoints().size() * 2];
            for (int j = 0; j < stroke.getPoints().size(); j++) {
                pts[j * 2] = (float) stroke.getPoints().get(j).getX();
                pts[j * 2 + 1] = (float) stroke.getPoints().get(j).getY();
            }
            inkList[i] = pts;
        }
        ((PDAnnotationInk) target).setInkList(inkList);
    }

    private void populateLine(PDAnnotation target, LineAnnotation line) throws IOException {
        setRgbColor(target, line.getColor());
        setBorderWidth(target, line.getStrokeWidth());
        setOpacity(target, line.getOpacity());
        PDAnnotationLine pdLine = (PDAnnotationLine) target;
        pdLine.setLine(new float[]{
                (float) line.getStart().getX(), (float) line.getStart().getY(),
                (float) line.getEnd().getX(), (float) line.getEnd().getY()});
        pdLine.setStartPointEndingStyle(line.getStartEnding().getPdfName());
        pdLine.setEndPointEndingStyle(line.getEndEnding().getPdfName());
        // 改修: 閉じた形の塗りつぶし色を線の色と同じにする（Acrobat と同じ指定）
        boolean hasEnding = !line.getStartEnding().isNone() || !line.getEndEnding().isNone();
        if (hasEnding) {
            Color color = line.getColor();
            pdLine.setInteriorColor(new PDColor(new float[]{
                    (float) color.getRed(), (float) color.getGreen(),
                    (float) color.getBlue()}, PDDeviceRGB.INSTANCE));
        } else {
            target.getCOSObject().removeItem(COSName.IC);
        }
    }

    /** 画像注釈（仕様22: /NM にマーカーを持ち自アプリ製を判別する）。 */
    private void populateImage(PDAnnotation target, ImageAnnotation image) {
        String nm = target.getCOSObject().getString(COSName.NM);
        if (nm == null || !nm.startsWith(ImageAnnotation.NM_PREFIX)) {
            target.setAnnotationName(image.markerName());
        }
        target.getCOSObject().setInt(PdfAnnotationReader.KEY_ROT,
                (int) Math.round(image.getRotation()));
    }

    private void setBorderWidth(PDAnnotation target, float width) {
        // PDFBox 3 は PDAnnotation に BS 辞書アクセサを持たないため /BS を直接操作する
        COSBase bsBase = target.getCOSObject().getDictionaryObject(COSName.BS);
        PDBorderStyleDictionary style = bsBase instanceof COSDictionary bs
                ? new PDBorderStyleDictionary(bs)
                : new PDBorderStyleDictionary();
        // 改修: Acrobat 製の細い線（例: 円の /W 0.2）を再生成しても太らせない
        style.setWidth(Math.max(0.1f, width));
        target.getCOSObject().setItem(COSName.BS, style);
    }

    /**
     * 塗りつぶし色（/IC）を書き出す（改修）。null（カラーなし）なら /IC を削除する。
     *
     * <p>Acrobat は「塗りつぶしなし」を /IC と /ca≒0 の組で表すことがあるため、
     * 色を設定したときは /ca を 1 にして、再読込時に塗りつぶしが消えないようにする。</p>
     */
    private void setInteriorFillColor(PDAnnotation target, Color fill) {
        COSDictionary dict = target.getCOSObject();
        if (fill == null) {
            dict.removeItem(COSName.IC);
            return;
        }
        COSArray ic = new COSArray();
        ic.add(new COSFloat((float) fill.getRed()));
        ic.add(new COSFloat((float) fill.getGreen()));
        ic.add(new COSFloat((float) fill.getBlue()));
        dict.setItem(COSName.IC, ic);
        dict.setFloat(PdfAnnotationReader.KEY_FILL_OPACITY, 1f);
    }

    private void setRgbColor(PDAnnotation target, Color color) {
        target.setColor(new PDColor(new float[]{
                (float) color.getRed(), (float) color.getGreen(), (float) color.getBlue()},
                PDDeviceRGB.INSTANCE));
    }

    /**
     * 不透明度をPDF標準キー /CA（annotation辞書のconstant opacity）へ書き出す。
     * 他ツールからも見える標準キーのため、PPAP2専用キーの代わりに使う。
     */
    private void setOpacity(PDAnnotation target, double opacity) {
        COSDictionary dict = target.getCOSObject();
        dict.removeItem(PdfAnnotationReader.KEY_OPACITY);
        if (opacity < 1) {
            dict.setFloat(COSName.CA, (float) opacity);
        } else {
            dict.removeItem(COSName.CA);
        }
    }

    /** モデルの矩形群を QuadPoints（仕様19通り）へ変換する。 */
    private static float[] toQuadPoints(List<Rectangle2D> quads) {
        float[] out = new float[quads.size() * 8];
        int i = 0;
        for (Rectangle2D q : quads) {
            out[i++] = (float) q.getMinX();
            out[i++] = (float) q.getMaxY();
            out[i++] = (float) q.getMaxX();
            out[i++] = (float) q.getMaxY();
            out[i++] = (float) q.getMinX();
            out[i++] = (float) q.getMinY();
            out[i++] = (float) q.getMaxX();
            out[i++] = (float) q.getMinY();
        }
        return out;
    }

    /** 保存成功後に全モデルの編集フラグを落とす。 */
    public static void markAllClean(PdfDocument doc) {
        for (PdfPage page : doc.getPages()) {
            for (PdfAnnotationObject model : page.getAnnotations()) {
                model.markClean();
            }
        }
    }
}
