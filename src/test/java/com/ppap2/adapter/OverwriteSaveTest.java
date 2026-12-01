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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

import org.apache.fontbox.cff.CFFParser;
import org.apache.fontbox.ttf.OTFParser;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.font.PDCIDFont;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.PdfDocument;

/**
 * 上書き保存の回帰テスト。
 *
 * <p>PDFBox は読み込み元ファイルを遅延読み込みするため、同じパスへ直接 save すると
 * 元PDFの埋め込みフォント等のストリームが破壊される（Acrobat で
 * 「埋め込みフォントを抽出できません」になる）。{@link PdfBoxDocumentAdapter#save} が
 * 一時ファイル経由で置換していることを、実在PDFの埋め込みフォント解析で検証する。</p>
 */
class OverwriteSaveTest {

    @TempDir
    Path tempDir;

    @Test
    void overwriteSaveKeepsEmbeddedFontsIntact() throws IOException {
        Path fixture = Path.of("user_test", "M02.pdf");
        assumeTrue(Files.isRegularFile(fixture),
                "user_test/M02.pdf が見つからないためスキップ");

        Path target = tempDir.resolve("overwrite.pdf");
        Files.copy(fixture, target, StandardCopyOption.REPLACE_EXISTING);

        PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
        try (PdfDocument doc = adapter.load(target)) {
            adapter.save(doc, target); // 読み込み元と同じパスへ上書き保存
        }

        try (PDDocument reloaded = Loader.loadPDF(target.toFile())) {
            assertEquals(8, reloaded.getNumberOfPages());
            int checked = 0;
            for (PDPage page : reloaded.getPages()) {
                PDResources resources = page.getResources();
                if (resources == null) {
                    continue;
                }
                for (COSName name : resources.getFontNames()) {
                    PDFont font = resources.getFont(name);
                    PDFontDescriptor descriptor = descriptor(font);
                    if (descriptor == null) {
                        continue;
                    }
                    if (descriptor.getFontFile2() == null
                            && descriptor.getFontFile3() == null) {
                        continue;
                    }
                    try {
                        parseFontProgram(font);
                    } catch (IOException e) {
                        fail("上書き保存で埋め込みフォントが破損: "
                                + safeName(font) + " : " + e);
                    }
                    checked++;
                }
            }
            assertTrue(checked > 0, "検証対象の埋め込みフォントが存在すること");
        }
    }

    /**
     * 旧バージョンが破損させた埋め込みフォント（復号できないストリーム）は、
     * 保存時に取り除かれ、Acrobat の「埋め込みフォントを抽出できません」警告が
     * 出ないファイルになる（改修）。文字はビューアの代替フォントで表示される。
     */
    @Test
    void saveRemovesBrokenEmbeddedFont() throws IOException {
        Path fixture = Path.of("user_test", "App1_original.pdf");
        assumeTrue(Files.isRegularFile(fixture),
                "user_test/App1_original.pdf が見つからないためスキップ");

        Path broken = tempDir.resolve("broken.pdf");
        // 元PDFの埋め込みフォントストリームを、復号できないデータに置き換える
        try (PDDocument pd = Loader.loadPDF(fixture.toFile())) {
            PDFont font = pd.getPage(0).getResources().getFont(COSName.getPDFName("T1_0"));
            PDStream fontFile = descriptor(font).getFontFile3();
            COSStream stream = fontFile.getCOSObject();
            stream.removeItem(COSName.FILTER);
            try (OutputStream out = stream.createOutputStream()) {
                out.write("this is not a FlateDecode stream".getBytes(StandardCharsets.US_ASCII));
            }
            stream.setItem(COSName.FILTER, COSName.FLATE_DECODE);
            pd.save(broken.toFile());
        }

        PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
        int repaired;
        try (PdfDocument doc = adapter.load(broken)) {
            repaired = adapter.save(doc, broken);
        }
        assertTrue(repaired > 0, "破損フォントが修復される");

        try (PDDocument reloaded = Loader.loadPDF(broken.toFile())) {
            PDFont font = reloaded.getPage(0).getResources()
                    .getFont(COSName.getPDFName("T1_0"));
            assertNull(descriptor(font).getFontFile3(),
                    "復号できない埋め込みフォントプログラムは取り除かれる");
            // 残った埋め込みフォントはすべて復号できる
            for (PDPage page : reloaded.getPages()) {
                for (COSName name : page.getResources().getFontNames()) {
                    PDFont f = page.getResources().getFont(name);
                    PDFontDescriptor d = descriptor(f);
                    if (d != null && d.getFontFile3() != null) {
                        parseFontProgram(f);
                    }
                }
            }
        }
    }

    /**
     * 復号はできるが CFF の構造が壊れているフォントプログラムも修復対象になる（改修）。
     * `user_test/textbox.pdf` の XVULBY+KozMinPr6N-Regular と同種（Acrobat が
     * 「埋め込みフォントを抽出できません」と警告する）ケース。
     */
    @Test
    void saveRemovesStructurallyBrokenCffFont() throws IOException {
        Path fixture = Path.of("user_test", "App1_original.pdf");
        assumeTrue(Files.isRegularFile(fixture),
                "user_test/App1_original.pdf が見つからないためスキップ");

        Path broken = tempDir.resolve("broken-cff.pdf");
        // Flate では復号できるが、CFF として解析できない最小データに置き換える
        try (PDDocument pd = Loader.loadPDF(fixture.toFile())) {
            PDFont font = pd.getPage(0).getResources().getFont(COSName.getPDFName("T1_0"));
            COSStream stream = descriptor(font).getFontFile3().getCOSObject();
            stream.removeItem(COSName.FILTER);
            try (OutputStream out = stream.createOutputStream()) {
                out.write(new byte[]{1, 0, 4, 2}); // CFF ヘッダのみ（中身なし）
            }
            pd.save(broken.toFile());
        }

        PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
        int repaired;
        try (PdfDocument doc = adapter.load(broken)) {
            repaired = adapter.save(doc, broken);
        }
        assertTrue(repaired > 0, "構造が壊れたCFFフォントプログラムが修復される");

        try (PDDocument reloaded = Loader.loadPDF(broken.toFile())) {
            PDFont font = reloaded.getPage(0).getResources()
                    .getFont(COSName.getPDFName("T1_0"));
            assertNull(descriptor(font).getFontFile3(),
                    "解析できないフォントプログラムは取り除かれる");
        }
    }

    /** 正常な埋め込みフォントは修復で取り除かれず、内容も変わらない。 */
    @Test
    void saveKeepsValidEmbeddedFont() throws IOException {
        Path fixture = Path.of("user_test", "App1_original.pdf");
        assumeTrue(Files.isRegularFile(fixture),
                "user_test/App1_original.pdf が見つからないためスキップ");

        byte[] original;
        try (PDDocument pd = Loader.loadPDF(fixture.toFile())) {
            PDFont font = pd.getPage(0).getResources().getFont(COSName.getPDFName("T1_0"));
            original = descriptor(font).getFontFile3().toByteArray();
        }
        assertTrue(original.length > 0);

        Path target = tempDir.resolve("valid.pdf");
        Files.copy(fixture, target, StandardCopyOption.REPLACE_EXISTING);
        PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
        int repaired;
        try (PdfDocument doc = adapter.load(target)) {
            repaired = adapter.save(doc, target);
        }
        assertEquals(0, repaired, "正常なフォントは修復対象にならない");

        try (PDDocument reloaded = Loader.loadPDF(target.toFile())) {
            PDFont font = reloaded.getPage(0).getResources()
                    .getFont(COSName.getPDFName("T1_0"));
            PDStream fontFile = descriptor(font).getFontFile3();
            assertNotNull(fontFile, "正常な埋め込みフォントは残る");
            assertTrue(Arrays.equals(original, fontFile.toByteArray()),
                    "埋め込みフォントの内容が保存前後で一致する");
        }
    }

    private static PDFontDescriptor descriptor(PDFont font) throws IOException {
        if (font instanceof PDType0Font type0
                && type0.getDescendantFont() instanceof PDCIDFont cidFont) {
            return cidFont.getFontDescriptor();
        }
        return font.getFontDescriptor();
    }

    /** 埋め込みフォントプログラムを FontBox で解析し、破損していないことを確認する。 */
    private static void parseFontProgram(PDFont font) throws IOException {
        PDFontDescriptor descriptor = descriptor(font);
        PDStream fontFile2 = descriptor.getFontFile2();
        if (fontFile2 != null) {
            try (InputStream in = fontFile2.createInputStream()) {
                new TTFParser().parseEmbedded(in);
            }
            return;
        }
        PDStream fontFile3 = descriptor.getFontFile3();
        if (fontFile3 == null) {
            return;
        }
        byte[] bytes = fontFile3.toByteArray();
        String subtype = fontFile3.getCOSObject().getNameAsString(COSName.SUBTYPE);
        if ("OpenType".equals(subtype)) {
            new OTFParser().parseEmbedded(new ByteArrayInputStream(bytes));
        } else {
            new CFFParser().parse(new RandomAccessReadBuffer(bytes));
        }
    }

    private static String safeName(PDFont font) {
        try {
            return font.getName();
        } catch (RuntimeException e) {
            return "?";
        }
    }
}
