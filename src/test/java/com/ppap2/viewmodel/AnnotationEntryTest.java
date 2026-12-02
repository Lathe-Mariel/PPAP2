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

package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationHighlight;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.junit.jupiter.api.Test;

import com.ppap2.model.LineEnding;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 赤入れ一覧・作業一覧の行生成ロジックのテスト（改修）。 */
class AnnotationEntryTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    private static final Rectangle2D RECT = new Rectangle2D(10, 10, 20, 20);

    @Test
    void groupEntryMatchesAnyMemberSelection() {
        PdfAnnotationObject a = new SquareAnnotation(RECT, RED, 2f);
        PdfAnnotationObject b = new SquareAnnotation(
                new Rectangle2D(40, 10, 20, 20), RED, 2f);
        MainViewModel.AnnotationEntry group = new MainViewModel.AnnotationEntry(
                0, a, "グループ", "2件（四角）", false, List.of(a, b));
        List<MainViewModel.AnnotationEntry> entries = List.of(group);

        assertEquals(List.of(group),
                MainViewModel.findEntriesForSelection(entries, List.of(b)),
                "グループ内のどのメンバーを選択しても同じ行が選ばれる");
        assertEquals(group,
                MainViewModel.findEntryForSelection(entries, List.of(b), null));

        MainViewModel.AnnotationEntry single = new MainViewModel.AnnotationEntry(
                0, a, "四角", "");
        assertEquals(List.of(a), single.members(), "単体行のメンバーは自分自身");
        assertFalse(single.isGroup());
    }

    @Test
    void commentIsLabeledAndShowsText() {
        PdfAnnotationObject a = new CommentAnnotation(RECT, "ここ要確認", "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, RED);
        assertEquals("コメント", MainViewModel.entryTypeLabel(a));
        assertEquals("ここ要確認", MainViewModel.entrySummary(a));
    }

    @Test
    void emptyCommentShowsPlaceholder() {
        PdfAnnotationObject a = new CommentAnnotation(RECT, "  ", "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, RED);
        assertEquals("（本文なし）", MainViewModel.entrySummary(a));
    }

    @Test
    void textMemoIsLabeledAndShowsText() {
        PdfAnnotationObject a = new TextMemoAnnotation(RECT, "差し替え候補", RED,
                TextMemoAnnotation.FONT_GOTHIC, 12);
        assertEquals("テキスト", MainViewModel.entryTypeLabel(a));
        assertEquals("差し替え候補", MainViewModel.entrySummary(a));
    }

    @Test
    void highlightShowsLineCount() {
        HighlightAnnotation a = new HighlightAnnotation(
                List.of(new Rectangle2D(0, 0, 10, 10), new Rectangle2D(0, 20, 10, 10)),
                HighlightAnnotation.YELLOW);
        assertEquals("ハイライト", MainViewModel.entryTypeLabel(a));
        assertEquals("2行", MainViewModel.entrySummary(a));
    }

    @Test
    void inkShowsStrokeCount() {
        InkAnnotation a = new InkAnnotation(RED, 2f, 1.0);
        a.addStroke(stroke(0, 0));
        a.addStroke(stroke(10, 10));
        assertEquals("手書き", MainViewModel.entryTypeLabel(a));
        assertEquals("2ストローク", MainViewModel.entrySummary(a));
    }

    @Test
    void lineVariantsAreLabeledByEndings() {
        assertEquals("直線", MainViewModel.entryTypeLabel(
                line(LineEnding.NONE, LineEnding.NONE)));
        assertEquals("矢印", MainViewModel.entryTypeLabel(
                line(LineEnding.NONE, LineEnding.CLOSED_ARROW)));
        assertEquals("矢印", MainViewModel.entryTypeLabel(
                line(LineEnding.DIAMOND, LineEnding.NONE)));
        assertEquals("両矢印", MainViewModel.entryTypeLabel(
                line(LineEnding.CLOSED_ARROW, LineEnding.OPEN_ARROW)));
    }

    @Test
    void groupedLineIsLabeledAsToritsume() {
        LineAnnotation a = line(LineEnding.NONE, LineEnding.NONE);
        a.setGroupId(UUID.randomUUID());
        assertEquals("取消線", MainViewModel.entryTypeLabel(a));
    }

    @Test
    void shapesAreLabeled() {
        assertEquals("四角", MainViewModel.entryTypeLabel(
                new SquareAnnotation(RECT, RED, 2f)));
        assertEquals("円", MainViewModel.entryTypeLabel(
                new CircleAnnotation(RECT, RED, 2f)));
    }

    // ------------------------------------------------- selection sync

    @Test
    void findsEntryForSelectedAnnotation() {
        CommentAnnotation a = comment("A");
        CommentAnnotation b = comment("B");
        List<MainViewModel.AnnotationEntry> entries = List.of(
                new MainViewModel.AnnotationEntry(0, a, "コメント", "A"),
                new MainViewModel.AnnotationEntry(0, b, "コメント", "B"));

        MainViewModel.AnnotationEntry found =
                MainViewModel.findEntryForSelection(entries, List.of(b), null);

        assertSame(entries.get(1), found);
    }

    @Test
    void keepsCurrentRowWhenStillSelectedByGroup() {
        CommentAnnotation a = comment("A");
        CommentAnnotation b = comment("B");
        MainViewModel.AnnotationEntry current =
                new MainViewModel.AnnotationEntry(0, b, "コメント", "B");
        List<MainViewModel.AnnotationEntry> entries = List.of(
                new MainViewModel.AnnotationEntry(0, a, "コメント", "A"), current);

        // グループ選択で両方が選択対象になっても、現在の行（B）を維持する
        MainViewModel.AnnotationEntry found = MainViewModel.findEntryForSelection(
                entries, List.of(a, b), current);

        assertSame(current, found);
    }

    @Test
    void findsAllEntriesForMultipleSelectedAnnotations() {
        CommentAnnotation a = comment("A");
        CommentAnnotation b = comment("B");
        SquareAnnotation square = new SquareAnnotation(RECT, RED, 2f);
        List<MainViewModel.AnnotationEntry> entries = List.of(
                new MainViewModel.AnnotationEntry(0, a, "コメント", "A"),
                new MainViewModel.AnnotationEntry(0, b, "コメント", "B"),
                new MainViewModel.AnnotationEntry(1, square, "四角", ""));

        // PDF上で2件選択 → 対応する2行が一覧の表示順で返る（改修）
        List<MainViewModel.AnnotationEntry> found =
                MainViewModel.findEntriesForSelection(entries, List.of(b, square));
        assertEquals(2, found.size());
        assertSame(entries.get(1), found.get(0));
        assertSame(entries.get(2), found.get(1));

        // 一覧に存在しない annotation は対象外
        assertTrue(MainViewModel.findEntriesForSelection(entries,
                List.of(new CircleAnnotation(RECT, RED, 2f))).isEmpty());
        assertTrue(MainViewModel.findEntriesForSelection(entries, List.of()).isEmpty());
    }

    @Test
    void returnsNullWhenNothingMatches() {
        CommentAnnotation a = comment("A");
        List<MainViewModel.AnnotationEntry> entries = List.of(
                new MainViewModel.AnnotationEntry(0, a, "コメント", "A"));

        assertNull(MainViewModel.findEntryForSelection(entries, List.of(), null));
        // 一覧に存在しない annotation（未対応annotation等）が選択された場合
        assertNull(MainViewModel.findEntryForSelection(entries,
                List.of(new SquareAnnotation(RECT, RED, 2f)), null));
    }

    // ------------------------------------------------- work list tracking

    @Test
    void editedTrackingAddsDirtyAnnotationsOnly() {
        CommentAnnotation dirty = comment("D");
        CommentAnnotation clean = comment("C");
        clean.markClean();
        Set<PdfAnnotationObject> edited = new LinkedHashSet<>();

        MainViewModel.updateEditedAnnotations(edited, List.of(dirty, clean));

        assertTrue(edited.contains(dirty));
        assertFalse(edited.contains(clean));
    }

    @Test
    void editedTrackingAddsAnnotationModifiedAfterBeingClean() {
        CommentAnnotation a = comment("A");
        a.markClean();
        Set<PdfAnnotationObject> edited = new LinkedHashSet<>();

        // 保存で clean になった後でも、再度編集すれば dirty になり追跡される
        a.translate(1, 1);
        MainViewModel.updateEditedAnnotations(edited, List.of(a));

        assertTrue(edited.contains(a));
    }

    @Test
    void editedTrackingRemovesAnnotationsNoLongerPresent() {
        CommentAnnotation a = comment("A");
        CommentAnnotation b = comment("B");
        Set<PdfAnnotationObject> edited = new LinkedHashSet<>();
        MainViewModel.updateEditedAnnotations(edited, List.of(a, b));

        // B が削除された（ドキュメントから消えた）
        MainViewModel.updateEditedAnnotations(edited, List.of(a));

        assertTrue(edited.contains(a));
        assertFalse(edited.contains(b));
    }

    @Test
    void editedTrackingKeepsAnnotationAfterMarkCleanOnSave() {
        CommentAnnotation a = comment("A");
        Set<PdfAnnotationObject> edited = new LinkedHashSet<>();
        MainViewModel.updateEditedAnnotations(edited, List.of(a));

        // 保存で dirty が解消されても、セッション中の編集として追跡を維持する
        a.markClean();
        MainViewModel.updateEditedAnnotations(edited, List.of(a));

        assertTrue(edited.contains(a));
    }

    @Test
    void entryAuthorUsesCommentAuthorOrPdfTitle() {
        CommentAnnotation comment = new CommentAnnotation(RECT, "x", "編集者A",
                LocalDateTime.now(), CommentStatus.OPEN, RED);
        assertEquals("編集者A", MainViewModel.entryAuthor(comment),
                "コメントはモデルの作成者を使う");

        PDAnnotationSquare original = new PDAnnotationSquare();
        original.getCOSObject().setString(COSName.T, "編集者B");
        SquareAnnotation square = new SquareAnnotation(original, RECT, RED, 1f);
        assertEquals("編集者B", MainViewModel.entryAuthor(square),
                "その他の annotation は PDF の /T を使う");

        assertEquals("", MainViewModel.entryAuthor(
                new SquareAnnotation(RECT, RED, 1f)), "作成者が無ければ空");

        SquareAnnotation created = new SquareAnnotation(RECT, RED, 1f);
        created.initAuthor("編集者C");
        assertEquals("編集者C", MainViewModel.entryAuthor(created),
                "モデルの編集者名を優先する");
    }

    @Test
    void workListItemMatchesAnnotationForRedlineBoldDisplay() {
        MainViewModel vm = new MainViewModel();
        try {
            CommentAnnotation a = comment("A");
            CommentAnnotation b = comment("B");
            vm.getWorkItems().add(new MainViewModel.AnnotationEntry(0, a, "コメント", "A"));

            assertTrue(vm.isWorkListItem(a), "作業一覧にあるannotationはtrue");
            assertFalse(vm.isWorkListItem(b), "作業一覧にないannotationはfalse");
            assertFalse(vm.isWorkListItem(null));
        } finally {
            vm.close();
        }
    }

    @Test
    void popupNoteIsReadFromOriginalContents() {
        PDAnnotationHighlight original = new PDAnnotationHighlight();
        original.setContents("  ハイライトへの注記  ");
        HighlightAnnotation highlight = new HighlightAnnotation(
                original, HighlightAnnotation.YELLOW, List.of(RECT));
        // 改修: ハイライト・図形はモデルが保持するポップアップノートを表示する
        highlight.initPopupNote(original.getContents());
        assertEquals("ハイライトへの注記", MainViewModel.entryPopupNote(highlight));

        // FreeText の本文・コメント本文はポップアップノート扱いしない
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", RED,
                TextMemoAnnotation.FONT_GOTHIC, 12);
        assertEquals("", MainViewModel.entryPopupNote(memo));
        CommentAnnotation comment = comment("コメント本文");
        assertEquals("", MainViewModel.entryPopupNote(comment));

        // 元 annotation の無い新規オブジェクトはノートなし
        HighlightAnnotation created = new HighlightAnnotation(
                List.of(RECT), HighlightAnnotation.YELLOW);
        assertEquals("", MainViewModel.entryPopupNote(created));
    }

    // ------------------------------------------------- helpers

    private static CommentAnnotation comment(String text) {
        return new CommentAnnotation(RECT, text, "編集者", LocalDateTime.now(),
                CommentStatus.OPEN, RED);
    }

    private static LineAnnotation line(LineEnding start, LineEnding end) {
        return new LineAnnotation(new Point2D(0, 0), new Point2D(50, 50), RED, 2f,
                start, end);
    }

    private static InkStroke stroke(double x, double y) {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(x, y, 0.5));
        return stroke;
    }
}
