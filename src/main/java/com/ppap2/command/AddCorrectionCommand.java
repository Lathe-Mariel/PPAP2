package com.ppap2.command;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.CorrectionType;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * 校正指示の追加（仕様17）。FreeText + Shape群を1グループ・1 undo で追加する。
 * CorrectionObject は保存されず、構成 annotation のみがページへ加わる。
 */
public final class AddCorrectionCommand implements UndoableCommand {

    private final PdfPage page;
    private final List<PdfAnnotationObject> members;
    private final String description;

    public AddCorrectionCommand(PdfPage page, List<PdfAnnotationObject> members,
            CorrectionType type) {
        this.page = page;
        this.members = new ArrayList<>(members);
        this.description = "校正指示（" + type.getLabel() + "）";
    }

    @Override
    public void execute() {
        page.getAnnotations().addAll(members);
    }

    @Override
    public void undo() {
        page.getAnnotations().removeAll(members);
    }

    @Override
    public String getDescription() {
        return description;
    }

    /** 構成メンバー（グループ選択用）。 */
    public List<PdfAnnotationObject> getMembers() {
        return members;
    }
}
