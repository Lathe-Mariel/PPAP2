package com.ppap2.adapter;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import com.ppap2.model.TextMemoAnnotation;

/**
 * appearance stream 用の日本語フォント解決。
 *
 * <p>外観名（gothic/mincho）を Windows のシステムフォントへ解決し、
 * サブセット埋め込み（Subtype=Type0）で返す。解決結果は文書単位でキャッシュする。</p>
 */
public final class PdfFontResolver implements AutoCloseable {

    private record FontCandidate(String path, List<String> names) {
    }

    private static final List<FontCandidate> GOTHIC = List.of(
            new FontCandidate("C:\\Windows\\Fonts\\YuGothM.ttc",
                    List.of("YuGothic-Medium", "YuGothic-Regular", "Yu Gothic Medium")),
            new FontCandidate("C:\\Windows\\Fonts\\msgothic.ttc",
                    List.of("MS-Gothic", "MSGothic", "MS PGothic", "MSPGothic")));

    private static final List<FontCandidate> MINCHO = List.of(
            new FontCandidate("C:\\Windows\\Fonts\\YuMincho.ttc",
                    List.of("YuMincho-Regular", "YuMincho-Light", "Yu Mincho Regular")),
            new FontCandidate("C:\\Windows\\Fonts\\msmincho.ttc",
                    List.of("MS-Mincho", "MSMincho", "MS PMincho", "MSPMincho")));

    private final PDDocument document;
    private final Map<String, PDFont> cache = new HashMap<>();
    private final List<TrueTypeCollection> collections = new ArrayList<>();

    public PdfFontResolver(PDDocument document) {
        this.document = document;
    }

    /**
     * 外観名（{@link TextMemoAnnotation#FONT_GOTHIC} / {@link TextMemoAnnotation#FONT_MINCHO}）
     * に対応する埋め込みフォントを返す。日本語フォントが無い場合はHelveticaへ劣化する。
     */
    public PDFont resolve(String fontFamily) throws IOException {
        String key = fontFamily == null ? TextMemoAnnotation.FONT_GOTHIC : fontFamily;
        PDFont cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        PDFont font = load(key);
        cache.put(key, font);
        return font;
    }

    private PDFont load(String fontFamily) throws IOException {
        List<FontCandidate> candidates =
                TextMemoAnnotation.FONT_MINCHO.equals(fontFamily) ? MINCHO : GOTHIC;
        for (FontCandidate candidate : candidates) {
            File file = new File(candidate.path());
            if (!file.isFile()) {
                continue;
            }
            TrueTypeFont ttf = openFont(file, candidate.names());
            if (ttf != null) {
                return PDType0Font.load(document, ttf, true);
            }
        }
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }

    private TrueTypeFont openFont(File file, List<String> names) {
        TrueTypeCollection collection = null;
        try {
            collection = new TrueTypeCollection(file);
            for (String name : names) {
                TrueTypeFont font = collection.getFontByName(name);
                if (font != null) {
                    collections.add(collection);
                    return font;
                }
            }
            collection.close();
        } catch (IOException e) {
            if (collection != null) {
                try {
                    collection.close();
                } catch (IOException ignore) {
                    // クローズ失敗は無視
                }
            }
        }
        return null;
    }

    @Override
    public void close() {
        for (TrueTypeCollection collection : collections) {
            try {
                collection.close();
            } catch (IOException ignore) {
                // クローズ失敗は無視
            }
        }
        collections.clear();
    }
}
