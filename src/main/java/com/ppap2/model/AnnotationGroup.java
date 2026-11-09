package com.ppap2.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 校正指示を構成する annotation 群（FreeText + Shape群）。
 * セッション内はグループ単位で選択・移動・Undoできる。
 * 保存時はメンバー個別の PDAnnotation へ分解される。
 */
public final class AnnotationGroup {

    private final UUID id;
    private final List<PdfAnnotationObject> members = new ArrayList<>();

    public AnnotationGroup() {
        this.id = UUID.randomUUID();
    }

    public UUID getId() {
        return id;
    }

    public List<PdfAnnotationObject> getMembers() {
        return members;
    }

    public void add(PdfAnnotationObject member) {
        member.setGroupId(id);
        members.add(member);
    }

    /** グループの外接矩形（ユーザー空間）。メンバーが無い場合は empty。 */
    public Optional<javafx.geometry.Rectangle2D> getBounds() {
        if (members.isEmpty()) {
            return Optional.empty();
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (PdfAnnotationObject m : members) {
            var b = m.getBounds();
            minX = Math.min(minX, b.getMinX());
            minY = Math.min(minY, b.getMinY());
            maxX = Math.max(maxX, b.getMaxX());
            maxY = Math.max(maxY, b.getMaxY());
        }
        return Optional.of(new javafx.geometry.Rectangle2D(minX, minY,
                maxX - minX, maxY - minY));
    }
}
