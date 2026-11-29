package com.ppap2.adapter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceEntry;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javafx.embed.swing.SwingFXUtils;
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
