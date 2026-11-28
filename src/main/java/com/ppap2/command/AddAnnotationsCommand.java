package com.ppap2.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * 複数の annotation をまとめてページへ追加するコマンド（1 操作 = 1 Undo）。
 *
 * <p>トルツメのように1回の操作で複数の annotation を作る場合に使う。
 * 構成メンバーは呼び出し側で {@link com.ppap2.model.AnnotationGroup} に
 * 束ねておくことで、グループ単位の選択・移動・削除ができる。</p>
 */
public final class AddAnnotationsCommand implements UndoableCommand {

    private final PdfPage page;
    private final List<PdfAnnotationObject> annotations;
    private final String description;

    public AddAnnotationsCommand(PdfPage page, List<PdfAnnotationObject> annotations,
            String description) {
        this.page = Objects.requireNonNull(page);
        this.annotations = new ArrayList<>(annotations);
        this.description = description;
    }

    @Override
    public void execute() {
        page.getAnnotations().addAll(annotations);
    }

    @Override
    public void undo() {
        page.getAnnotations().removeAll(annotations);
    }

    @Override
    public String getDescription() {
        return description;
    }

    /** 構成メンバー（グループ選択用）。 */
    public List<PdfAnnotationObject> getMembers() {
        return List.copyOf(annotations);
    }
}
