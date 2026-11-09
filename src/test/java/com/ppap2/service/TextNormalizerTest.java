package com.ppap2.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * 検索・リンタ用の正規化（仕様3・16 オプション）の検証。
 * 長さが保存されることで正規化後の一致位置がそのまま文字位置へ対応する。
 */
class TextNormalizerTest {

    @Test
    void lowercasesWhenCaseInsensitive() {
        assertEquals("abc def", TextNormalizer.normalize("AbC dEF", false, true));
    }

    @Test
    void keepsCaseWhenCaseSensitive() {
        assertEquals("AbC dEF", TextNormalizer.normalize("AbC dEF", true, true));
    }

    @Test
    void convertsFullWidthToHalfWidthWhenWidthInsensitive() {
        // 大文字小文字も区別しないため全て小文字化される
        assertEquals("ai ai", TextNormalizer.normalize("ＡＩ ａｉ", false, false));
    }

    @Test
    void keepsFullWidthWhenWidthSensitive() {
        // 全角半角は区別（全角のまま）・大文字小文字は区別しない（小文字化）
        assertEquals("ａｉ ａｉ", TextNormalizer.normalize("ＡＩ ａｉ", false, true));
    }

    @Test
    void convertsIdeographicSpaceToHalfSpace() {
        assertEquals("a b", TextNormalizer.normalize("a\u3000b", false, false));
    }

    @Test
    void combinesCaseAndWidthOptions() {
        // 全角英字＋大文字混在 → 全て半角小文字へ
        assertEquals("abc", TextNormalizer.normalize("ＡｂＣ", false, false));
        // 全角半角のみ無視（大文字小文字は区別）→ 半角のまま大文字
        assertEquals("AbC", TextNormalizer.normalize("ＡｂＣ", true, false));
    }

    @Test
    void preservesLengthForEveryCombination() {
        String source = "Ａｂｃ９！　xY";
        for (boolean cs : new boolean[] {true, false}) {
            for (boolean ws : new boolean[] {true, false}) {
                String normalized = TextNormalizer.normalize(source, cs, ws);
                assertEquals(source.length(), normalized.length(),
                        "cs=" + cs + ", ws=" + ws + " でも長さは保存されること");
            }
        }
    }

    @Test
    void nullReturnsEmpty() {
        assertEquals("", TextNormalizer.normalize(null, false, false));
        assertEquals("", TextNormalizer.normalize(null, true, true));
    }
}
