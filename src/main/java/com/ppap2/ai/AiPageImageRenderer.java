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

package com.ppap2.ai;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javafx.geometry.Rectangle2D;

/**
 * AI校正で「画像で渡す」場合に、PDF の各ページを JPEG へ変換する（改修）。
 *
 * <p>画像は表示方向（ページ回転適用後）で描画する。座標変換の基準が分かるよう、
 * 描画倍率を {@link Images#scale()} で返す（画像ピクセル ÷ 倍率 = 表示ポイント）。</p>
 */
final class AiPageImageRenderer {

    /** AI へ渡すページ画像の描画倍率（2.0 = 200%）。 */
    static final double SCALE = 2.0;

    private static final float JPEG_QUALITY = 0.9f;

    private AiPageImageRenderer() {
    }

    /**
     * PDF の全ページを一時ディレクトリへ JPEG 出力する。
     * 返り値の {@link Images#close()} で一時ディレクトリを削除する。
     */
    static Images render(Path pdf) throws IOException {
        Path directory = Files.createTempDirectory("ppap2-ai-pages-");
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            PDFRenderer renderer = new PDFRenderer(document);
            // ページ内容のみを描画する（注釈はPDFビューワ側で別レイヤー表示）
            renderer.setAnnotationsFilter(annotation -> false);
            int pageCount = document.getNumberOfPages();
            List<Rectangle2D> pageSizes = new ArrayList<>(pageCount);
            for (int i = 0; i < pageCount; i++) {
                PDPage page = document.getPage(i);
                pageSizes.add(displaySize(page));
                BufferedImage image = renderer.renderImage(
                        i, (float) SCALE, ImageType.RGB);
                writeJpeg(image, directory.resolve(fileName(i + 1)));
            }
            return new Images(directory, pageCount, SCALE, pageSizes);
        } catch (IOException e) {
            deleteRecursively(directory);
            throw e;
        } catch (RuntimeException e) {
            deleteRecursively(directory);
            throw e;
        }
    }

    /** ページ番号（1始まり）に対応する画像ファイル名。 */
    static String fileName(int page1based) {
        return String.format("page-%04d.jpg", page1based);
    }

    /** ページの表示サイズ（回転適用後のポイント）。 */
    private static Rectangle2D displaySize(PDPage page) {
        var box = page.getCropBox();
        double width = box.getWidth();
        double height = box.getHeight();
        int rotation = Math.floorMod(page.getRotation(), 360);
        if (rotation == 90 || rotation == 270) {
            double swap = width;
            width = height;
            height = swap;
        }
        return new Rectangle2D(0, 0, width, height);
    }

    private static void writeJpeg(BufferedImage image, Path file) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        if (!writers.hasNext()) {
            throw new IOException("JPEG エンコーダが利用できません。");
        }
        ImageWriter writer = writers.next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
                writer.setOutput(out);
                writer.write(null, new IIOImage(image, null, null), param);
            }
        } finally {
            writer.dispose();
        }
    }

    /** 一時ディレクトリを再帰的に削除する（失敗は無視）。 */
    static void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignore) {
                    // 削除失敗は無視する
                }
            });
        } catch (IOException ignore) {
            // 探索失敗は無視する
        }
    }

    /**
     * 出力したページ画像の情報（改修）。
     *
     * @param directory 画像の一時ディレクトリ
     * @param pageCount ページ数
     * @param scale     描画倍率
     * @param pageSizes 各ページの表示サイズ（回転適用後のポイント）
     */
    record Images(Path directory, int pageCount, double scale,
            List<Rectangle2D> pageSizes) implements AutoCloseable {

        Images {
            pageSizes = List.copyOf(pageSizes == null ? List.of() : pageSizes);
        }

        @Override
        public void close() {
            deleteRecursively(directory);
        }
    }
}
