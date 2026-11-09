package com.ppap2.model;

import javafx.geometry.Rectangle2D;

/** 検索・リンタの一致位置（1件分）。 */
public final class SearchHit {

    private final int pageIndex;
    /** 一致文字列。 */
    private final String matchedText;
    /** 一致位置の表示空間矩形。 */
    private final Rectangle2D bounds;
    /** リンタワード（通常検索では null）。 */
    private final LinterWord linterWord;

    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds) {
        this(pageIndex, matchedText, bounds, null);
    }

    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds, LinterWord linterWord) {
        this.pageIndex = pageIndex;
        this.matchedText = matchedText;
        this.bounds = bounds;
        this.linterWord = linterWord;
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public String getMatchedText() {
        return matchedText;
    }

    public Rectangle2D getBounds() {
        return bounds;
    }

    public LinterWord getLinterWord() {
        return linterWord;
    }
}
