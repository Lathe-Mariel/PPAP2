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

package com.ppap2.model;

/**
 * コメント（Subtype=Text）のアイコン種別（改修）。
 *
 * <p>Acrobat の「注釈のプロパティ」－「外観」－「アイコン」に合わせ、
 * PDF 標準の /Name 値（Table 172）を保持する。PPAP2 がコメントを保存すると、
 * この値を /Name へ書き込み、Acrobat が対応する標準アイコンで表示する。</p>
 */
public enum CommentIcon {

    /** コメント（吹き出し・Acrobat の既定）。 */
    COMMENT("Comment", "コメント", "💬"),
    /** キー。 */
    KEY("Key", "キー", "🔑"),
    /** ノート。 */
    NOTE("Note", "ノート", "📝"),
    /** ヘルプ（疑問符）。 */
    HELP("Help", "ヘルプ", "❓"),
    /** 新規段落。 */
    NEW_PARAGRAPH("NewParagraph", "新規段落", "↩"),
    /** 段落。 */
    PARAGRAPH("Paragraph", "段落", "¶"),
    /** 挿入。 */
    INSERT("Insert", "挿入", "⌃");

    private final String pdfName;
    private final String label;
    private final String glyph;

    CommentIcon(String pdfName, String label, String glyph) {
        this.pdfName = pdfName;
        this.label = label;
        this.glyph = glyph;
    }

    /** PDF の /Name に保存する値。 */
    public String getPdfName() {
        return pdfName;
    }

    /** プロパティやメニューに表示する名前。 */
    public String getLabel() {
        return label;
    }

    /** 画面上のコメントアイコンに表示する文字。 */
    public String getGlyph() {
        return glyph;
    }

    /** PDF の /Name からアイコン種別を復元する（未知の値は既定のコメント）。 */
    public static CommentIcon fromPdfName(String pdfName) {
        if (pdfName != null) {
            for (CommentIcon icon : values()) {
                if (icon.pdfName.equals(pdfName)) {
                    return icon;
                }
            }
        }
        return COMMENT;
    }
}
