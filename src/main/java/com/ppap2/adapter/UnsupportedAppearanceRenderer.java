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

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.WeakHashMap;

import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceEntry;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.effect.BlendMode;
import javafx.scene.image.Image;

/**
 * annotation の appearance stream をラスタライズする（仕様9: 表示のみ）。
 *
 * <p>未対応annotation の表示に加え、改修でテキストメモ（FreeText）の
 * Acrobat 等が生成した appearance をそのまま表示する用途にも使う。</p>
 *
 * <p>annotation の /Rect をそのまま CropBox とする一時ページへ、annotation の
 * 浅いコピーを載せて描画する。描画中の書き込み（PageDrawer は appearance 欠損時に
 * appearance を自動生成して annotation へ書き込む）はコピーへ吸収され、
 * 元の PDAnnotation は一切変更されない。appearance を持たない annotation は
 * 描画すると自動生成が走るため、事前検査でフォールバック表示へ委ねる。
 * 一時ページの回転を元ページと同一にすることで、出力画像は表示空間と
 * 同じ向き（回転適用済み・90/270で幅高さ入れ替え）となる。</p>
 */
public final class UnsupportedAppearanceRenderer {

    /** 描画スケール（未対応annotationは拡大表示も前提に2倍で精細化）。 */
    private static final float RENDER_SCALE = 2f;

    /** キャッシュ上限（超えたら全消し。未対応annotationの数は実用上これで足りる）。 */
    private static final int CACHE_LIMIT = 64;

    /**
     * キャッシュキー。annotation・ページ回転・appearance stream・描画倍率で同一視する。
     * appearance stream も含めるのは、保存時に appearance が再生成された
     * FreeText（テキストメモ）で古い画像を返さないため。
     * 弱参照キーにより文書を閉じればエントリも開放される。
     */
    private record CacheKey(PDAnnotation annotation, int rotation, COSStream appearance,
            float scale) {
    }

    private final Map<CacheKey, Image> cache = new WeakHashMap<>();

    /**
     * annotation の appearance を画像化する。
     *
     * @param annotation 元のannotation（変更されない）
     * @param pageRotation 属するページの回転角
     * @return 画像。appearance を持たない・描画に失敗する場合は null（フォールバック表示）
     */
    public synchronized Image render(PDAnnotation annotation, int pageRotation) {
        return render(annotation, pageRotation, RENDER_SCALE);
    }

    /**
     * annotation の appearance を指定倍率で画像化する（改修: テキストメモ用）。
     *
     * @param annotation 元のannotation（変更されない）
     * @param pageRotation 属するページの回転角
     * @param scale 描画倍率（1 = 72dpi）
     * @return 画像。appearance を持たない・描画に失敗する場合は null（フォールバック表示）
     */
    public synchronized Image render(PDAnnotation annotation, int pageRotation, float scale) {
        if (annotation == null || !Float.isFinite(scale) || scale <= 0) {
            return null;
        }
        CacheKey key = new CacheKey(annotation, pageRotation,
                appearanceStreamOf(annotation), scale);
        Image cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        Image image = doRender(annotation, pageRotation, scale);
        if (image != null) {
            if (cache.size() >= CACHE_LIMIT) {
                cache.clear();
            }
            cache.put(key, image);
        }
        return image;
    }

    /**
     * appearance stream の ExtGState に設定された合成モード（/BM）を返す。
     *
     * <p>Acrobat のハイライト色の Ink は、appearance を
     * 「/BM /Multiply」で描く。この appearance を単独でラスタライズすると
     * 下地と合成されない（透明背景への描画になる）ため、表示時に JavaFX 側で
     * 同じ合成モードを適用する必要がある。未設定・未対応のモードは
     * {@link BlendMode#SRC_OVER}（通常合成）。</p>
     */
    public static BlendMode appearanceBlendMode(PDAnnotation annotation) {
        PDResources resources = normalResourcesOf(annotation);
        if (resources == null) {
            return BlendMode.SRC_OVER;
        }
        for (COSName name : resources.getExtGStateNames()) {
            PDExtendedGraphicsState state = resources.getExtGState(name);
            if (state == null || state.getBlendMode() == null) {
                continue;
            }
            BlendMode mode = toFxBlendMode(state.getBlendMode().getCOSName().getName());
            if (mode != BlendMode.SRC_OVER) {
                return mode;
            }
        }
        return BlendMode.SRC_OVER;
    }

    /**
     * appearance stream が線をストローク描画するときの線幅（w 演算子）を返す。
     *
     * <p>Acrobat のハイライト色ペンは外観を「塗りつぶしポリゴン」で持ち、
     * w 演算子が無い（幅0のストロークのみ）。この場合は null を返す。
     * 呼び出し側は /BS /W などから実幅を決める。</p>
     */
    public static Float appearanceStrokeWidth(PDAnnotation annotation) {
        COSStream stream = appearanceStreamOf(annotation);
        if (stream == null) {
            return null;
        }
        try (InputStream in = stream.createInputStream()) {
            return positiveStrokeWidthOf(new String(in.readAllBytes(),
                    StandardCharsets.ISO_8859_1));
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * コンテンツストリーム中の、実際に線を描くパス（S, s, B, B*, b, b*）に
     * 適用される正の線幅を返す。塗りつぶしのみ・線幅0なら null。
     */
    private static Float positiveStrokeWidthOf(String contents) {
        float width = 1f;  // PDF の初期線幅
        String[] tokens = contents.split("\\s+");
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if ("w".equals(token) && i > 0) {
                try {
                    width = Float.parseFloat(tokens[i - 1]);
                } catch (NumberFormatException ignore) {
                    // 数値でない並び（文字列等）は無視する
                }
            } else if (width > 0 && isStrokePaintOperator(token)) {
                return width;
            }
        }
        return null;
    }

    private static boolean isStrokePaintOperator(String token) {
        return "S".equals(token) || "s".equals(token)
                || "B".equals(token) || "B*".equals(token)
                || "b".equals(token) || "b*".equals(token);
    }

    /** PDF の合成モード名（/BM）を JavaFX の BlendMode へ変換する。 */
    private static BlendMode toFxBlendMode(String pdfName) {
        return switch (pdfName) {
            case "Multiply" -> BlendMode.MULTIPLY;
            case "Screen" -> BlendMode.SCREEN;
            case "Overlay" -> BlendMode.OVERLAY;
            case "Darken" -> BlendMode.DARKEN;
            case "Lighten" -> BlendMode.LIGHTEN;
            case "ColorDodge" -> BlendMode.COLOR_DODGE;
            case "ColorBurn" -> BlendMode.COLOR_BURN;
            case "HardLight" -> BlendMode.HARD_LIGHT;
            case "SoftLight" -> BlendMode.SOFT_LIGHT;
            case "Difference" -> BlendMode.DIFFERENCE;
            case "Exclusion" -> BlendMode.EXCLUSION;
            default -> BlendMode.SRC_OVER;
        };
    }

    /** 通常 appearance のリソース（無い・サブ辞書の場合は null）。 */
    private static PDResources normalResourcesOf(PDAnnotation annotation) {
        PDAppearanceDictionary appearance = annotation.getAppearance();
        if (appearance == null || appearance.getNormalAppearance() == null
                || !appearance.getNormalAppearance().isStream()) {
            return null;
        }
        return appearance.getNormalAppearance().getAppearanceStream().getResources();
    }

    /** 通常 appearance のストリーム（無い・サブ辞書の場合は null）。 */
    private static COSStream appearanceStreamOf(PDAnnotation annotation) {
        PDAppearanceDictionary appearance = annotation.getAppearance();
        if (appearance == null || appearance.getNormalAppearance() == null
                || !appearance.getNormalAppearance().isStream()) {
            return null;
        }
        return appearance.getNormalAppearance().getAppearanceStream().getCOSObject();
    }

    private Image doRender(PDAnnotation annotation, int pageRotation, float scale) {
        PDAppearanceDictionary appearance = annotation.getAppearance();
        if (appearance == null) {
            return null;
        }
        PDAppearanceEntry normal = appearance.getNormalAppearance();
        if (normal == null || (!normal.isStream() && normal.getSubDictionary().isEmpty())) {
            // appearance が無い annotation を描画すると PDFBox が appearance を
            // 自動生成して書き込むため（＝元annotationの変更）、描画しない
            return null;
        }
        PDRectangle rect = annotation.getRectangle();
        if (rect == null || rect.getWidth() <= 0 || rect.getHeight() <= 0) {
            return null;
        }
        try (PDDocument tmp = new PDDocument()) {
            // 浅いコピー: 書き込みはコピーへ吸収。appearance stream 等
            // 共有オブジェクトは読み取りのみで元文書に影響しない
            COSDictionary copy = new COSDictionary();
            copy.addAll(annotation.getCOSObject());
            PDAnnotation copyAnnotation = PDAnnotation.createAnnotation(copy);

            PDPage tmpPage = new PDPage(new PDRectangle(
                    rect.getLowerLeftX(), rect.getLowerLeftY(),
                    rect.getWidth(), rect.getHeight()));
            tmpPage.setRotation(pageRotation);
            tmp.addPage(tmpPage);
            tmpPage.getAnnotations().add(copyAnnotation);

            PDFRenderer renderer = new PDFRenderer(tmp);
            renderer.setSubsamplingAllowed(true);
            // ARGB: 透過を保持しページ本文の上に重ねられるようにする
            BufferedImage raster = renderer.renderImage(0, scale, ImageType.ARGB);
            return SwingFXUtils.toFXImage(raster, null);
        } catch (IOException | RuntimeException e) {
            // appearance が破損している場合などはフォールバック表示へ
            return null;
        }
    }
}
