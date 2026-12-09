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
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import org.apache.fontbox.cff.CFFParser;
import org.apache.fontbox.ttf.OTFParser;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import com.ppap2.model.PdfDocument;

/**
 * PDFBox とモデルを繋ぐアダプタ。
 *
 * <p>レンダリング・保存・テキスト抽出など {@link PDDocument} へのアクセスは
 * すべて {@link PdfDocument#getLock()} の排他ロックで直列化する（PDFBox は
 * 同一文書の並行読み取りにも対応していないため）。
 * annotation の保存時の温存・再生成は PdfAnnotationWriter が担当する。</p>
 */
public final class PdfBoxDocumentAdapter {

    /** PDFファイルを読み込み、モデルを構築する。 */
    public PdfDocument load(Path path) throws IOException {
        PDDocument pd = Loader.loadPDF(path.toFile());
        try {
            PdfDocument doc = new PdfDocument(pd, path);
            return doc;
        } catch (RuntimeException e) {
            pd.close();
            throw e;
        }
    }

    /**
     * ページをラスタライズする（ページ回転は自動適用される）。
     *
     * <p>annotation はオーバーレイ（JavaFXノード）で描画するため、
     * ラスタへの描画を全て抑止する。これにより二重描画を防ぎ、また
     * PDFBox が appearance 欠損 annotation へ appearance を自動生成
     * （＝未編集annotationの変更）するのを防ぐ。</p>
     */
    public BufferedImage renderPage(PdfDocument doc, int pageIndex, float scale) throws IOException {
        doc.getLock().lock();
        try {
            if (pageIndex < 0 || pageIndex >= doc.getPageCount()) {
                return null;
            }
            PDFRenderer renderer = new PDFRenderer(doc.getPdDocument());
            renderer.setSubsamplingAllowed(true);
            renderer.setAnnotationsFilter(annotation -> false);
            return renderer.renderImage(pageIndex, scale, ImageType.RGB);
        } finally {
            doc.getLock().unlock();
        }
    }

    /**
     * ドキュメントを保存する。annotation 反映は PdfAnnotationWriter が事前に行う。
     *
     * <p>改修: 上書き保存では、PDFBox が読み込み元ファイルを遅延読み込みしたまま
     * 同じパスへ書き込むため、元PDFの埋め込みフォントやページ内容のストリームが
     * 破壊され、Acrobat で「埋め込みフォントを抽出できません」等のエラーになる。
     * 必ず同一ディレクトリの一時ファイルへ保存してから置換する。</p>
     *
     * <p>改修: 旧バージョンが破損させたPDF（埋め込みフォントのストリームが壊れている）
     * を再保存するときは、壊れたフォントプログラムを取り除いてビューアの代替フォントで
     * 表示させる（Acrobat の「埋め込みフォントを抽出できません」警告を防ぐ）。</p>
     *
     * @return 修復した壊れた埋め込みフォントの数（0 = 修復不要）
     */
    public int save(PdfDocument doc, Path path) throws IOException {
        doc.getLock().lock();
        Path temp = null;
        try {
            int repaired = repairBrokenEmbeddedFonts(doc.getPdDocument());
            Path target = path.toAbsolutePath();
            temp = Files.createTempFile(target.getParent(), "ppap2-", ".pdf.tmp");
            doc.getPdDocument().save(temp.toFile());
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
            return repaired;
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignore) {
                    // 一時ファイルの削除失敗は無視（保存自体の成否には影響しない）
                }
            }
            doc.getLock().unlock();
        }
    }

    /**
     * 参照用のコピーを書き出す（AI校正の入力用・改修）。
     *
     * <p>未保存のページ編集（削除・並べ替え・回転・挿入など）を反映した
     * 現在のページ構成で PDF を書き出す。読み込み元のファイルを AI に渡すと、
     * 未保存のページ編集が反映されず、AI が返すページ番号とビューワの
     * ページ番号がずれる（ページ番号が範囲外になる）。</p>
     *
     * <p>annotation モデルの変更は反映しない（校正はページ内容のテキストを
     * 対象とするため）。書き出し先を読み込み元と変えても、元ファイルの
     * 内容は変更されない。</p>
     */
    public void saveSnapshot(PdfDocument doc, Path target) throws IOException {
        doc.getLock().lock();
        try {
            doc.getPdDocument().save(target.toFile());
        } finally {
            doc.getLock().unlock();
        }
    }

    /**
     * 復号できない埋め込みフォントプログラムを文書から取り除く。
     *
     * <p>旧バージョンの上書き保存でフォントストリームが破損したPDFを開くと、
     * Acrobat は「埋め込みフォント『…』を抽出できません」と警告する。破損した
     * プログラムは表示にも使えないため、フォントディクショナリから参照を外して
     * ビューアの代替フォントへ委ねる（警告が出ず、文字は代替フォントで表示される）。</p>
     *
     * @return 取り除いたフォントプログラムの数
     */
    private static int repairBrokenEmbeddedFonts(PDDocument pd) {
        Set<COSBase> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        int repaired = 0;
        for (PDPage page : pd.getPages()) {
            repaired += repairResources(
                    page.getCOSObject().getDictionaryObject(COSName.RESOURCES), visited);
            try {
                for (PDAnnotation annotation : page.getAnnotations()) {
                    repaired += repairAppearance(annotation.getCOSObject(), visited);
                }
            } catch (IOException ignore) {
                // annotation を読めなくても保存自体は続行する
            }
        }
        try {
            PDAcroForm acroForm = pd.getDocumentCatalog().getAcroForm();
            if (acroForm != null && acroForm.getDefaultResources() != null) {
                repaired += repairResources(
                        acroForm.getDefaultResources().getCOSObject(), visited);
            }
        } catch (RuntimeException ignore) {
            // AcroForm が壊れていても保存自体は続行する
        }
        return repaired;
    }

    /** リソース辞書（ページ・フォームXObject・AcroForm/DR）内のフォントを検査する。 */
    private static int repairResources(COSBase resourcesBase, Set<COSBase> visited) {
        if (!(resourcesBase instanceof COSDictionary resources) || !visited.add(resources)) {
            return 0;
        }
        int repaired = 0;
        if (resources.getDictionaryObject(COSName.FONT)
                instanceof COSDictionary fonts) {
            for (COSName key : fonts.keySet()) {
                if (fonts.getDictionaryObject(key) instanceof COSDictionary font) {
                    repaired += repairFont(font);
                }
            }
        }
        // フォームXObject のリソースも再帰的に検査する（画像XObject は読まない）
        if (resources.getDictionaryObject(COSName.XOBJECT)
                instanceof COSDictionary xObjects) {
            for (COSName key : xObjects.keySet()) {
                if (xObjects.getDictionaryObject(key) instanceof COSStream form
                        && COSName.FORM.equals(form.getDictionaryObject(COSName.SUBTYPE))) {
                    repaired += repairResources(
                            form.getDictionaryObject(COSName.RESOURCES), visited);
                }
            }
        }
        return repaired;
    }

    /** フォント辞書（および Type0 の子孫フォント）の埋め込みプログラムを検査する。 */
    private static int repairFont(COSDictionary font) {
        int repaired = 0;
        if (font.getDictionaryObject(COSName.FONT_DESC) instanceof COSDictionary descriptor) {
            repaired += repairDescriptor(descriptor);
        }
        if (font.getDictionaryObject(COSName.DESCENDANT_FONTS) instanceof COSArray descendants) {
            for (int i = 0; i < descendants.size(); i++) {
                if (descendants.getObject(i) instanceof COSDictionary descendant
                        && descendant.getDictionaryObject(COSName.FONT_DESC)
                                instanceof COSDictionary descriptor) {
                    repaired += repairDescriptor(descriptor);
                }
            }
        }
        return repaired;
    }

    /** フォントディスクリプタから復号・解析できない埋め込みプログラムを取り除く。 */
    private static int repairDescriptor(COSDictionary descriptor) {
        int repaired = 0;
        for (COSName key : new COSName[]{COSName.FONT_FILE, COSName.FONT_FILE2,
                COSName.FONT_FILE3}) {
            if (descriptor.getDictionaryObject(key) instanceof COSStream stream
                    && !isUsableFontProgram(stream, key)) {
                descriptor.removeItem(key);
                repaired++;
            }
        }
        return repaired;
    }

    /**
     * 埋め込みフォントプログラムが復号・解析できるか（改修）。
     *
     * <p>復号できるだけでは不十分で、CFF/TrueType の構造が壊れていると
     * Acrobat は「埋め込みフォント『…』を抽出できません」と警告する。
     * FontBox のパーサで実際に読めるかを確認し、読めないものは修復対象とする。</p>
     */
    private static boolean isUsableFontProgram(COSStream stream, COSName key) {
        byte[] data;
        try (InputStream in = stream.createInputStream()) {
            data = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            return false;
        }
        if (data.length == 0) {
            return false;
        }
        try {
            if (COSName.FONT_FILE2.equals(key)) {
                return new TTFParser().parseEmbedded(new ByteArrayInputStream(data)) != null;
            }
            if (COSName.FONT_FILE3.equals(key)) {
                String subtype = stream.getNameAsString(COSName.SUBTYPE);
                if ("OpenType".equals(subtype)) {
                    return new OTFParser().parseEmbedded(new ByteArrayInputStream(data)) != null;
                }
                return !new CFFParser().parse(new RandomAccessReadBuffer(data)).isEmpty();
            }
            // /FontFile（Type1）は復号できれば可（FontBox の Type1Parser は非公開）
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** annotation の appearance（/AP の N/R/D）が参照するリソースを検査する。 */
    private static int repairAppearance(COSDictionary annotation, Set<COSBase> visited) {
        if (!(annotation.getDictionaryObject(COSName.AP) instanceof COSDictionary appearances)) {
            return 0;
        }
        int repaired = 0;
        for (COSName state : new COSName[]{COSName.N, COSName.R, COSName.D}) {
            COSBase entry = appearances.getDictionaryObject(state);
            if (entry instanceof COSStream stream) {
                repaired += repairResources(
                        stream.getDictionaryObject(COSName.RESOURCES), visited);
            } else if (entry instanceof COSDictionary states) {
                for (COSName key : states.keySet()) {
                    if (states.getDictionaryObject(key) instanceof COSStream stream) {
                        repaired += repairResources(
                                stream.getDictionaryObject(COSName.RESOURCES), visited);
                    }
                }
            }
        }
        return repaired;
    }
}
