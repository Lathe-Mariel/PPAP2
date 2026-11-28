package com.ppap2.adapter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import com.ppap2.model.PdfDocument;

/**
 * PDFBox とモデルを繋ぐアダプタ。
 *
 * <p>レンダリングは read ロック、保存は write ロックで文書操作と排他する。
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
        doc.getLock().readLock().lock();
        try {
            if (pageIndex < 0 || pageIndex >= doc.getPageCount()) {
                return null;
            }
            PDFRenderer renderer = new PDFRenderer(doc.getPdDocument());
            renderer.setSubsamplingAllowed(true);
            renderer.setAnnotationsFilter(annotation -> false);
            return renderer.renderImage(pageIndex, scale, ImageType.RGB);
        } finally {
            doc.getLock().readLock().unlock();
        }
    }

    /**
     * ドキュメントを保存する。annotation 反映は PdfAnnotationWriter が事前に行う。
     *
     * <p>改修: 上書き保存では、PDFBox が読み込み元ファイルを遅延読み込みしたまま
     * 同じパスへ書き込むため、元PDFの埋め込みフォントやページ内容のストリームが
     * 破壊され、Acrobat で「埋め込みフォントを抽出できません」等のエラーになる。
     * 必ず同一ディレクトリの一時ファイルへ保存してから置換する。</p>
     */
    public void save(PdfDocument doc, Path path) throws IOException {
        doc.getLock().writeLock().lock();
        Path temp = null;
        try {
            Path target = path.toAbsolutePath();
            temp = Files.createTempFile(target.getParent(), "ppap2-", ".pdf.tmp");
            doc.getPdDocument().save(temp.toFile());
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignore) {
                    // 一時ファイルの削除失敗は無視（保存自体の成否には影響しない）
                }
            }
            doc.getLock().writeLock().unlock();
        }
    }
}
