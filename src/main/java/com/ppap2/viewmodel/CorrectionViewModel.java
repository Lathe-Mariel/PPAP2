package com.ppap2.viewmodel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ppap2.command.AddCorrectionCommand;
import com.ppap2.command.UndoManager;
import com.ppap2.model.CorrectionObject;
import com.ppap2.model.CorrectionType;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.service.CorrectionRenderer;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * 校正指示の生成（仕様17〜19）。
 *
 * <p>Text Select の選択範囲から {@link CorrectionObject} を組み立て、
 * {@link CorrectionRenderer} で annotation 群（FreeText + Shape群）へ分解して
 * 1 undo でページへ追加する。CorrectionObject 自体は保存されず、
 * セッション中の一覧のみに残る（仕様20: 再読込では annotation 単位で扱う）。</p>
 */
public final class CorrectionViewModel {

    /** 校正指示一覧の1行分（セッション中のみ有効）。 */
    public record CorrectionEntry(int pageIndex, CorrectionType type, String note,
            List<PdfAnnotationObject> members) {
    }

    private final UndoManager undoManager;
    private final Runnable modifiedNotifier;
    /** グループID → エントリ（undo/redo で一時的に消えた分も含めて保持）。 */
    private final Map<UUID, CorrectionEntry> entries = new LinkedHashMap<>();
    private final ObservableList<CorrectionEntry> corrections = FXCollections.observableArrayList();

    public CorrectionViewModel(UndoManager undoManager, Runnable modifiedNotifier) {
        this.undoManager = undoManager;
        this.modifiedNotifier = modifiedNotifier;
    }

    public ObservableList<CorrectionEntry> getCorrections() {
        return corrections;
    }

    /**
     * 選択範囲へ校正指示を作成する（1指示 = 1グループ = 1 undo）。
     *
     * @return 追加された annotation 群（作成しなかった場合は空）
     */
    public List<PdfAnnotationObject> create(PdfPage page, PdfSelection selection,
            CorrectionType type, String note) {
        if (page == null || selection == null || selection.isEmpty()) {
            return List.of();
        }
        CorrectionObject correction = new CorrectionObject(
                type, selection.getLineRects(), type.getLabel(), note);
        List<PdfAnnotationObject> members = CorrectionRenderer.render(correction, page);
        if (members.isEmpty()) {
            return List.of();
        }
        undoManager.execute(new AddCorrectionCommand(page, members, type));
        if (modifiedNotifier != null) {
            modifiedNotifier.run();
        }
        UUID groupId = members.get(0).getGroupId().orElse(null);
        if (groupId != null) {
            entries.put(groupId, new CorrectionEntry(
                    page.getPageIndex(), type, note, List.copyOf(members)));
        }
        refresh(page.getOwner());
        return members;
    }

    /**
     * 文書の実状に合わせて一覧を再構築する（undo/redo・削除後に呼ぶ）。
     * ページ上に実在するメンバーが無い指示は一覧から外れる。
     */
    public void refresh(PdfDocument doc) {
        corrections.setAll(aliveEntries(doc));
    }

    /** 文書を読み込み直した際に全エントリを破棄する。 */
    public void clear() {
        entries.clear();
        corrections.clear();
    }

    private List<CorrectionEntry> aliveEntries(PdfDocument doc) {
        List<CorrectionEntry> alive = new ArrayList<>();
        if (doc == null) {
            return alive;
        }
        for (CorrectionEntry entry : entries.values()) {
            if (entry.pageIndex() >= 0 && entry.pageIndex() < doc.getPageCount()
                    && hasAliveMember(doc.getPage(entry.pageIndex()), entry.members())) {
                alive.add(entry);
            }
        }
        return alive;
    }

    private static boolean hasAliveMember(PdfPage page, List<PdfAnnotationObject> members) {
        for (PdfAnnotationObject member : members) {
            if (page.getAnnotations().contains(member)) {
                return true;
            }
        }
        return false;
    }
}
