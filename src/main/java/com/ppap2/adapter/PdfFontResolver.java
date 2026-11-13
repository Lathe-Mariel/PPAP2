package com.ppap2.adapter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.fontbox.ttf.TTFSubsetter;
import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDCIDFont;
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
 *
 * <p>改修: PDFBox 標準の {@code PDType0Font.load(doc, ttf, true)} が作るサブセットは
 * cmap テーブルを持たない（TrueTypeEmbedder の保持テーブル固定リストに cmap が無い）。
 * cmap は TrueType 仕様で必須のため、Acrobat は保存PDFを開くたびに
 * 「保存された埋め込みフォントを抽出できない」と警告する。そこで公開APIの
 * {@link TTFSubsetter}（テーブル制限なし）で自前サブセットを作り
 * （cmap 付き）、それを完全埋め込みとして渡す。</p>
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

    /** サブセット名の前置タグ（6文字+「+」。gothic/mincho で分ける）。 */
    private static final String TAG_GOTHIC = "PPAP2G+";
    private static final String TAG_MINCHO = "PPAP2M+";

    /**
     * サブセットへ残すテーブル。PDFBox標準のTrueTypeEmbedderと同じ一覧に
     * cmap・name・post・OS/2 を足したもの（cmap が無いとAcrobatが
     * 「埋め込みフォントを抽出できない」と警告するため）。
     */
    private static final List<String> SUBSET_TABLES = List.of(
            "head", "hhea", "loca", "maxp", "cvt ", "prep", "glyf", "hmtx", "fpgm",
            "gasp", "cmap", "name", "post", "OS/2");

    private final PDDocument document;
    private final Map<String, PDFont> cache = new HashMap<>();
    private final List<TrueTypeCollection> collections = new ArrayList<>();
    /** サブセット化対象の文字（コードポイント）。resolve より前に集めておく。 */
    private final Set<Integer> codePoints = new LinkedHashSet<>();

    public PdfFontResolver(PDDocument document) {
        this.document = document;
    }

    /**
     * appearance に描く文字をサブセット対象へ追加する。
     * フォント生成（{@link #resolve}）より前に、該当文書の全メモの本文を渡しておく。
     */
    public void addText(String text) {
        if (text == null) {
            return;
        }
        text.codePoints().forEach(codePoints::add);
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
        String tag = TextMemoAnnotation.FONT_MINCHO.equals(fontFamily) ? TAG_MINCHO : TAG_GOTHIC;
        for (FontCandidate candidate : candidates) {
            File file = new File(candidate.path());
            if (!file.isFile()) {
                continue;
            }
            TrueTypeFont ttf = openFont(file, candidate.names());
            if (ttf != null) {
                PDFont font = embedSubsetWithCmap(ttf, tag);
                if (font != null) {
                    return font;
                }
                // 自前サブセットに失敗した場合のみPDFBox標準の動作へ戻る
                // （cmap 無しサブセット: Acrobat は警告を出すが表示はできる）
                return PDType0Font.load(document, ttf, true);
            }
        }
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }

    /**
     * cmap テーブル付きのサブセットを自前生成し、完全埋め込み（再サブセット無し）で
     * 返す。失敗した場合は null（呼び出し側がPDFBox標準へフォールバックする）。
     */
    private PDFont embedSubsetWithCmap(TrueTypeFont ttf, String tag) {
        ByteArrayOutputStream bos;
        try {
            TTFSubsetter subsetter = new TTFSubsetter(ttf, SUBSET_TABLES);
            // 対象文字が空のままフォントを埋め込むと cmap が生成されないため、
            // 最低でも空白1文字を含める
            subsetter.addAll(codePoints.isEmpty() ? Set.of((int) ' ') : codePoints);
            subsetter.setPrefix(tag);
            bos = new ByteArrayOutputStream();
            subsetter.writeToStream(bos);
        } catch (IOException | RuntimeException e) {
            // 非BMP文字など TTFSubsetter が対応しない場合
            return null;
        }
        byte[] subset = fixOs2Version(bos.toByteArray());
        try {
            // embedSubset=false: 保存時にPDFBoxへ再サブセットさせない
            // （再サブセットされると cmap が取り除かれる）
            PDFont font = PDType0Font.load(document,
                    new ByteArrayInputStream(subset), false);
            addCidSet(font, subset);
            return font;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 改修: サブセットCIDフォントの FontDescriptor に /CIDSet（存在するCIDの
     * ビットマスク）を書く。PDF仕様ではサブセットCIDフォントに必須で、無いと
     * Acrobat が埋め込みフォントを抽出できないことがある。
     * 自前サブセットは全グリフを保持するため、全ビットを立てる。
     */
    private void addCidSet(PDFont font, byte[] subsetBytes) {
        if (!(font instanceof PDType0Font type0)) {
            return;
        }
        int glyphs = countGlyphs(subsetBytes);
        int bytesLen = (glyphs + 7) / 8;
        byte[] bits = new byte[bytesLen];
        for (int i = 0; i < glyphs; i += 8) {
            // 存在するCIDは先頭から連続しているため、バイト単位で全ビット立てる
            for (int b = 0; b < 8 && i + b < glyphs; b++) {
                bits[i / 8] |= (byte) (0x80 >> b);
            }
        }
        COSStream stream = document.getDocument().createCOSStream();
        try (var out = stream.createOutputStream()) {
            out.write(bits);
        } catch (IOException e) {
            return;
        }
        if (type0.getDescendantFont() instanceof PDCIDFont cidFont
                && cidFont.getFontDescriptor() != null) {
            cidFont.getFontDescriptor().getCOSObject()
                    .setItem(COSName.getPDFName("CIDSet"), stream);
        }
    }

    /** サブセットTTFの maxp テーブルから numGlyphs を読む。 */
    private static int countGlyphs(byte[] font) {
        int numTables = ((font[4] & 0xFF) << 8) | (font[5] & 0xFF);
        for (int i = 0; i < numTables; i++) {
            int entry = 12 + i * 16;
            String tag = new String(font, entry, 4, StandardCharsets.US_ASCII);
            if ("maxp".equals(tag)) {
                int offset = ((font[entry + 8] & 0xFF) << 24) | ((font[entry + 9] & 0xFF) << 16)
                        | ((font[entry + 10] & 0xFF) << 8) | (font[entry + 11] & 0xFF);
                return ((font[offset + 4] & 0xFF) << 8) | (font[offset + 5] & 0xFF);
            }
        }
        return 0;
    }

    /**
     * 改修: TTFSubsetter は OS/2 テーブルを元フォントの version のまま書きながら
     * 長さを78バイトに固定する。version 4/5 のフォント（YuGothic等）では不正な
     * （切り詰められた）OS/2 になり、Acrobat が埋め込みフォントを抽出できなくなる。
     * そこで version を 0 に書き換える（78バイトは OS/2 v0 として完全に有効）。
     * 併せて OS/2 のチェックサムと head の checkSumAdjustment を再計算する。
     */
    private static byte[] fixOs2Version(byte[] font) {
        int numTables = ((font[4] & 0xFF) << 8) | (font[5] & 0xFF);
        int os2Offset = -1;
        int os2Entry = -1;
        int headOffset = -1;
        for (int i = 0; i < numTables; i++) {
            int entry = 12 + i * 16;
            String tag = new String(font, entry, 4, StandardCharsets.US_ASCII);
            int offset = ((font[entry + 8] & 0xFF) << 24) | ((font[entry + 9] & 0xFF) << 16)
                    | ((font[entry + 10] & 0xFF) << 8) | (font[entry + 11] & 0xFF);
            if ("OS/2".equals(tag)) {
                os2Entry = entry;
                os2Offset = offset;
            } else if ("head".equals(tag)) {
                headOffset = offset;
            }
        }
        if (os2Offset < 0 || headOffset < 0) {
            return font;
        }
        // OS/2 version を 0 へ（先頭2バイト）
        font[os2Offset] = 0;
        font[os2Offset + 1] = 0;
        // OS/2 のテーブルチェックサムを再計算してディレクトリへ
        long checksum = tableChecksum(font, os2Offset, 78);
        font[os2Entry + 4] = (byte) (checksum >>> 24);
        font[os2Entry + 5] = (byte) (checksum >>> 16);
        font[os2Entry + 6] = (byte) (checksum >>> 8);
        font[os2Entry + 7] = (byte) checksum;
        // head.checkSumAdjustment を再計算する
        // （仕様: 0クリアした状態でファイル全体のチェックサムを取り
        //   0xB1B0AFBA から引く。head の当該フィールドは先頭から9バイト目）
        font[headOffset + 8] = 0;
        font[headOffset + 9] = 0;
        font[headOffset + 10] = 0;
        font[headOffset + 11] = 0;
        long total = 0;
        for (int i = 0; i + 4 <= font.length; i += 4) {
            total += ((font[i] & 0xFFL) << 24) | ((font[i + 1] & 0xFFL) << 16)
                    | ((font[i + 2] & 0xFFL) << 8) | (font[i + 3] & 0xFFL);
        }
        // 末尾の余り（3バイト以下）は0パディング扱いで加算
        int rest = font.length % 4;
        if (rest != 0) {
            long tail = 0;
            for (int i = font.length - rest; i < font.length; i++) {
                tail = (tail << 8) | (font[i] & 0xFFL);
            }
            total += tail << (8 * (4 - rest));
        }
        long adjustment = 0xB1B0AFBAL - (total & 0xFFFFFFFFL);
        font[headOffset + 8] = (byte) (adjustment >>> 24);
        font[headOffset + 9] = (byte) (adjustment >>> 16);
        font[headOffset + 10] = (byte) (adjustment >>> 8);
        font[headOffset + 11] = (byte) adjustment;
        return font;
    }

    /** テーブルデータのチェックサム（4バイト境界まで0パディングして加算）。 */
    private static long tableChecksum(byte[] font, int offset, int length) {
        long sum = 0;
        int end = offset + length;
        for (int i = offset; i + 4 <= end; i += 4) {
            sum += ((font[i] & 0xFFL) << 24) | ((font[i + 1] & 0xFFL) << 16)
                    | ((font[i + 2] & 0xFFL) << 8) | (font[i + 3] & 0xFFL);
        }
        int rest = length % 4;
        if (rest != 0) {
            long tail = 0;
            for (int i = end - rest; i < end; i++) {
                tail = (tail << 8) | (font[i] & 0xFFL);
            }
            sum += tail << (8 * (4 - rest));
        }
        return sum & 0xFFFFFFFFL;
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
