package com.ppap2.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.ppap2.model.PdfAnnotationObject;

/**
 * annotation の移動。ドラッグ開始〜終了で1コマンド（1 Undo）。
 * 複数選択（グループ化された annotation を含む）を同時に移動できる。
 */
public final class MoveObjectCommand implements UndoableCommand {

    private final List<PdfAnnotationObject> targets;
    private final double dx;
    private final double dy;

    public MoveObjectCommand(List<PdfAnnotationObject> targets, double dx, double dy) {
        this.targets = new ArrayList<>(targets);
        this.dx = dx;
        this.dy = dy;
    }

    @Override
    public void execute() {
        for (PdfAnnotationObject target : targets) {
            target.translate(dx, dy);
        }
    }

    @Override
    public void undo() {
        for (PdfAnnotationObject target : targets) {
            target.translate(-dx, -dy);
        }
    }

    @Override
    public String getDescription() {
        return targets.size() == 1 ? "移動" : "移動（" + targets.size() + "オブジェクト）";
    }

    public List<PdfAnnotationObject> getTargets() {
        return Objects.requireNonNull(List.copyOf(targets));
    }
}
