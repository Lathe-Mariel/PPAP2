package com.ppap2.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CorrectionObject;
import com.ppap2.model.CorrectionType;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 校正指示9種（仕様17〜19）の annotation 群への分解を検証する。
 *
 * <p>対象行矩形は表示空間（Y下向き）で与え、生成物はユーザー空間になる。
 * 全メンバーは赤（校正赤字）で同一グループIDを共有する。</p>
 */
class CorrectionRendererTest {

    @TempDir
    Path tempDir;

    private PdfDocument document;

    @AfterEach
    void tearDown() throws IOException {
        if (document != null) {
            document.close();
        }
    }

    private PdfPage page() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("render.pdf"), 1);
        document = new PdfBoxDocumentAdapter().load(pdf);
        return document.getPage(0);
    }

    private static List<Rectangle2D> twoLines() {
        return List.of(new Rectangle2D(72, 100, 300, 12), new Rectangle2D(72, 120, 280, 12));
    }

    @Test
    void deleteRendersStrikePerLine() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.DELETE, twoLines(), "削除", null), page());
        assertEquals(2, members.size(), "対象2行 = 取消線2本");
        for (int i = 0; i < 2; i++) {
            LineAnnotation line = (LineAnnotation) members.get(i);
            assertEquals(CorrectionRenderer.CORRECTION_COLOR, line.getColor(),
                    "校正指示は赤字");
            // 取消線は水平（ユーザー空間）
            assertEquals(line.getStart().getY(), line.getEnd().getY(), 0.01);
        }
        // 対象行の中央高さに引かれる（表示Y106 → ユーザーY842-106=736）
        LineAnnotation strike = (LineAnnotation) members.get(0);
        assertEquals(736, strike.getStart().getY(), 0.5);
        assertEquals(72, strike.getStart().getX(), 0.5);
        assertEquals(372, strike.getEnd().getX(), 0.5);
    }

    @Test
    void insertRendersCaretAndLabel() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.INSERT, twoLines(), "挿入", "追記文字"), page());
        assertEquals(3, members.size(), "挿入記号2本 + FreeText");
        assertEquals(2, members.stream().filter(m -> m instanceof LineAnnotation).count());
        TextMemoAnnotation label = (TextMemoAnnotation) members.get(2);
        assertEquals("追記文字", label.getText());
    }

    @Test
    void insertWithoutNoteRendersCaretOnly() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.INSERT, twoLines(), "挿入", null), page());
        assertEquals(2, members.size(), "注記なし = 挿入記号のみ");
    }

    @Test
    void replaceRendersStrikeAndCorrectedText() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.REPLACE, twoLines(), "修正", "直した結果"), page());
        assertEquals(3, members.size(), "取消線 + 修正後文字列");
        TextMemoAnnotation label = (TextMemoAnnotation) members.get(2);
        assertEquals("直した結果", label.getText());
    }

    @Test
    void lineBreakRendersSymbolAndVerticalLine() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.LINE_BREAK, twoLines(), "改行", null), page());
        assertEquals(2, members.size(), "FreeText（↵） + 縦線");
        TextMemoAnnotation label = (TextMemoAnnotation) members.get(0);
        assertEquals("↵", label.getText());
    }

    @Test
    void toritsumeRendersStrikeOnly() throws IOException {
        // 仕様19: 取り消し線のみ（リーダー線・指示語は描かない）
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.TORITSUME, twoLines(), "トルツメ", null), page());
        assertEquals(2, members.size(), "対象2行 = 取消線2本のみ");
        assertEquals(2, members.stream()
                .filter(m -> m instanceof LineAnnotation).count(),
                "全メンバーが取消線 Line");
        assertEquals(0, members.stream()
                .filter(m -> m instanceof TextMemoAnnotation
                        || m instanceof SquareAnnotation
                        || m instanceof CircleAnnotation).count(),
                "指示語・囲み線は使わない");
    }

    @Test
    void tsumeAndAkiRenderLabelAndArrowLeader() throws IOException {
        for (CorrectionType type : new CorrectionType[]{CorrectionType.TSUME, CorrectionType.AKI}) {
            List<PdfAnnotationObject> members = CorrectionRenderer.render(
                    new CorrectionObject(type, twoLines(), type.getLabel(), null), page());
            assertEquals(2, members.size(), type + ": 指示語 + 矢印リーダー");
            assertEquals(type.getLabel(), ((TextMemoAnnotation) members.get(0)).getText());
            LineAnnotation leader = (LineAnnotation) members.get(1);
            assertEquals(com.ppap2.model.ArrowStyle.END_ARROW, leader.getArrowStyle());
        }
    }

    @Test
    void moveRendersSquareArrowAndLabel() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.MOVE, twoLines(), "移動", null), page());
        assertEquals(3, members.size(), "囲み + 矢印 + 指示語");
        assertEquals(1, members.stream().filter(m -> m instanceof SquareAnnotation).count());
        LineAnnotation arrow = members.stream()
                .filter(m -> m instanceof LineAnnotation)
                .map(m -> (LineAnnotation) m)
                .findFirst().orElseThrow();
        assertEquals(com.ppap2.model.ArrowStyle.END_ARROW, arrow.getArrowStyle());
    }

    @Test
    void confirmRendersCircleLabelAndLeader() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.CONFIRM, twoLines(), "要確認", null), page());
        assertEquals(3, members.size(), "円囲み + 指示語 + リーダー線");
        assertEquals(1, members.stream().filter(m -> m instanceof CircleAnnotation).count());
    }

    @Test
    void allMembersShareGroupAndAreRed() throws IOException {
        for (CorrectionType type : CorrectionType.values()) {
            List<PdfAnnotationObject> members = CorrectionRenderer.render(
                    new CorrectionObject(type, twoLines(), type.getLabel(), "注"), page());
            if (members.isEmpty()) {
                continue;
            }
            UUID groupId = members.get(0).getGroupId().orElseThrow();
            for (PdfAnnotationObject member : members) {
                assertEquals(groupId, member.getGroupId().orElseThrow(),
                        type + " のメンバーは同一グループ");
                assertEquals(Color.rgb(220, 40, 40), member.getColor(),
                        type + " は校正赤字");
            }
        }
    }

    @Test
    void emptyTargetRendersNothing() throws IOException {
        List<PdfAnnotationObject> members = CorrectionRenderer.render(
                new CorrectionObject(CorrectionType.DELETE, List.of(), "削除", null), page());
        assertTrue(members.isEmpty(), "対象行なし = 生成しない");
    }
}
