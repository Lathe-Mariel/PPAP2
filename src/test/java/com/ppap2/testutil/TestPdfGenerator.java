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

package com.ppap2.testutil;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationUnderline;

/**
 * テスト用PDFを生成するユーティリティ。
 *
 * <ul>
 *   <li>複数ページのテキストを含むPDF</li>
 *   <li>スキャン相当（画像のみ・テキストなし）ページ</li>
 *   <li>他ツール製annotation（フェーズ3以降のテストで使用）</li>
 * </ul>
 */
public final class TestPdfGenerator {

    private TestPdfGenerator() {
    }

    /** 指定ページ数のテキストPDFを生成する。各ページに「Page N」と日本語テキスト行を含む。 */
    public static Path generateTextPdf(Path file, int pageCount) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pageCount; i++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(FontName.HELVETICA), 18);
                    cs.newLineAtOffset(72, 770);
                    cs.showText("Page " + (i + 1));
                    cs.endText();
                    cs.beginText();
                    cs.setFont(new PDType1Font(FontName.HELVETICA), 12);
                    cs.newLineAtOffset(72, 740);
                    cs.showText("The quick brown fox jumps over the lazy dog. OpenAI and AI are here.");
                    cs.endText();
                    cs.beginText();
                    cs.setFont(new PDType1Font(FontName.HELVETICA), 12);
                    cs.newLineAtOffset(72, 720);
                    cs.showText("Line 2: linter words AI OpenAI appear here.");
                    cs.endText();
                }
            }
            doc.save(file.toFile());
        }
        return file;
    }

    /**
     * 特殊リンタ（クーリエ・上付き）検証用のPDFを生成する（改修）。
     *
     * <ul>
     *   <li>1行目: Helvetica の文章の間に Courier の "Courier" を混在</li>
     *   <li>2行目: "E=mc" のあとに上付き（7pt・5pt持ち上げ）の "2"</li>
     *   <li>3行目: 小さな文字（7pt）を通常のベースラインで配置（上付きではない）</li>
     * </ul>
     */
    public static Path generateSpecialLintPdf(Path file) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                // Courier の混在
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 12);
                cs.newLineAtOffset(72, 720);
                cs.showText("Normal ");
                cs.setFont(new PDType1Font(FontName.COURIER), 12);
                cs.showText("Courier");
                cs.setFont(new PDType1Font(FontName.HELVETICA), 12);
                cs.showText(" text");
                cs.endText();
                // 上付き（E=mc²）
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 12);
                cs.newLineAtOffset(72, 690);
                cs.showText("E=mc");
                cs.setFont(new PDType1Font(FontName.HELVETICA), 7);
                cs.setTextRise(5);
                cs.showText("2");
                cs.setTextRise(0);
                cs.endText();
                // 小さな文字（上付きではない。ベースラインは同じ）
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 7);
                cs.newLineAtOffset(72, 660);
                cs.showText("small");
                cs.endText();
            }
            doc.save(file.toFile());
        }
        return file;
    }

    /**
     * 見出し行の下に大きい文字の本文行を置いたPDFを生成する（特殊リンタの回帰用）。
     * 見出し行を上付き文字と誤判定しないことを確認する。
     */
    public static Path generateHeadingOverBodyPdf(Path file) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 14);
                cs.newLineAtOffset(72, 750);
                cs.showText("Heading line");
                cs.endText();
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 17);
                cs.newLineAtOffset(72, 741);
                cs.showText("BODY TEXT");
                cs.endText();
            }
            doc.save(file.toFile());
        }
        return file;
    }

    /**
     * 2段組テキストPDFを生成する（Text Select の段対応テスト用）。
     * 左段は "left line N alpha beta gamma"、右段は "right line N delta epsilon zeta"。
     */
    public static Path generateTwoColumnTextPdf(Path file, int lines) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float leftX = 50;
                float rightX = 330;
                float topY = 750;
                float lineHeight = 18;
                for (int i = 0; i < lines; i++) {
                    float y = topY - i * lineHeight;
                    cs.beginText();
                    cs.setFont(new PDType1Font(FontName.HELVETICA), 11);
                    cs.newLineAtOffset(leftX, y);
                    cs.showText("left line " + (i + 1) + " alpha beta gamma");
                    cs.endText();
                    cs.beginText();
                    cs.setFont(new PDType1Font(FontName.HELVETICA), 11);
                    cs.newLineAtOffset(rightX, y);
                    cs.showText("right line " + (i + 1) + " delta epsilon zeta");
                    cs.endText();
                }
            }
            doc.save(file.toFile());
        }
        return file;
    }

    /** 画像のみのページ（スキャン相当・テキストなし）を末尾に1ページ追加したPDFを生成する。 */
    public static Path generateScanPdf(Path file) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            // テキスト1ページ + スキャン相当1ページ
            PDPage textPage = new PDPage(PDRectangle.A4);
            doc.addPage(textPage);
            try (PDPageContentStream cs = new PDPageContentStream(doc, textPage)) {
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 18);
                cs.newLineAtOffset(72, 770);
                cs.showText("Text page");
                cs.endText();
            }

            PDPage scanPage = new PDPage(PDRectangle.A4);
            doc.addPage(scanPage);
            PDImageXObject image = LosslessFactory.createFromImage(doc,
                    createScanLikeImage());
            try (PDPageContentStream cs = new PDPageContentStream(doc, scanPage)) {
                cs.drawImage(image, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            doc.save(file.toFile());
        }
        return file;
    }

    /** スキャン風の画像（白地に灰色の「走り書き」風ノイズ）を作成する。 */
    private static BufferedImage createScanLikeImage() {
        int w = 595;
        int h = 842;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.DARK_GRAY);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 20));
        for (int line = 0; line < 12; line++) {
            g.drawString("scanned line " + (line + 1), 40, 60 + line * 50);
        }
        g.dispose();
        return img;
    }

    /**
     * 他ツール製annotationを含むPDFを生成する。
     *
     * <ul>
     *   <li>ページ1: appearance付き Underline（Acrobat等は保存時に /AP を生成する）
     *       + appearance無し Link（フォールバック表示対象）</li>
     *   <li>ページ2: 90度回転したページ + appearance付き Underline</li>
     * </ul>
     *
     * <p>StrikeOut は PPAP2 の対応型になったため、未対応annotationの検証には
     * 引き続き未対応の Underline を使う（改修）。</p>
     */
    public static Path generateForeignAnnotationPdf(Path file) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(FontName.HELVETICA), 12);
                cs.newLineAtOffset(72, 720);
                cs.showText("Foreign annotations page 1");
                cs.endText();
            }
            page.getAnnotations().add(underline(72, 690, 300, 14, doc));
            PDAnnotationLink link = new PDAnnotationLink();
            link.setRectangle(new PDRectangle(72, 660, 200, 14));
            page.getAnnotations().add(link);

            PDPage rotated = new PDPage(PDRectangle.A4);
            rotated.setRotation(90);
            doc.addPage(rotated);
            rotated.getAnnotations().add(underline(100, 600, 200, 14, doc));

            doc.save(file.toFile());
        }
        return file;
    }

    /** appearance stream を生成した Underline を作成する（QuadPoints は仕様19通り）。 */
    private static PDAnnotationUnderline underline(float x, float y, float w, float h,
            PDDocument doc) throws IOException {
        PDAnnotationUnderline underline = new PDAnnotationUnderline();
        underline.setRectangle(new PDRectangle(x, y, w, h));
        underline.setQuadPoints(new float[]{x, y + h, x + w, y + h, x, y, x + w, y});
        underline.setColor(new PDColor(new float[]{1, 0, 0}, PDDeviceRGB.INSTANCE));
        underline.constructAppearances(doc);
        return underline;
    }

    /**
     * 2段組で、左段の折り返し位置に単語が分断されているPDFを生成する
     * （検索・リンタの行またぎ対応テスト用・改修）。
     *
     * <p>左段1行目を "Left Open "（末尾空白）、2行目を "AI test line" とするため、
     * 単純な文字矩形の連結順（行ごとに左右段が交互）では "OpenAI" が連続しない。
     * 段ごとの読み順に並べ、行端の空白を取り除くことで一致することを確認する。</p>
     */
    public static Path generateSplitWordTwoColumnPdf(Path file) throws IOException {
        String[][] columns = {
                {"Left column sample text Open ", "AI test line with more words",
                        "left third line with more words", "left fourth line with more words"},
                {"Right column sample text here", "right second line with more words",
                        "right third line with more words", "right fourth line with more words"}
        };
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                PDType1Font font = new PDType1Font(FontName.HELVETICA);
                for (int column = 0; column < 2; column++) {
                    float x = column == 0 ? 72 : 320;
                    for (int row = 0; row < 4; row++) {
                        cs.beginText();
                        cs.setFont(font, 10);
                        cs.newLineAtOffset(x, 700 - row * 14);
                        cs.showText(columns[column][row]);
                        cs.endText();
                    }
                }
            }
            doc.save(file.toFile());
        }
        return file;
    }

    /** テスト用の一時ファイルパス（target/test-pdfs 配下）。 */
    public static Path tempPath(String name) throws IOException {
        File dir = new File("target/test-pdfs");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        return dir.toPath().resolve(name);
    }

    /** 複数ページPDFの各ページテキスト（検索テスト用の期待値）。 */
    public static List<String> samplePageTexts(int pageCount) {
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < pageCount; i++) {
            texts.add("Page " + (i + 1)
                    + " The quick brown fox jumps over the lazy dog. OpenAI and AI are here."
                    + " Line 2: linter words AI OpenAI appear here.");
        }
        return texts;
    }
}
