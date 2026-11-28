package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.apache.fontbox.cff.CFFParser;
import org.apache.fontbox.ttf.OTFParser;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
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
