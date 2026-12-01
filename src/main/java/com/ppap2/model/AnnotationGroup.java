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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 複数の annotation を1つの操作単位として束ねる（トルツメ等）。
 * セッション内はグループ単位で選択・移動・Undoできる。
 * グループIDは保存PDFには含まれない（再読込後は個別 annotation として扱う）。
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
