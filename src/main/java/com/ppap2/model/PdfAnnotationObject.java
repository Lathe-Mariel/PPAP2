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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 全注釈オブジェクトの基底クラス。
 *
 * <p>bounds は PDF ユーザー空間（原点は左下、Y軸は上向き）で保持する。
 * 編集されていない annotation は dirty=false であり、保存時に元の
 * {@link PDAnnotation} が温存される（他ツール製 annotation を破壊しない）。</p>
 */
public abstract class PdfAnnotationObject {

    private final UUID id;
    private PDAnnotation original;
    private Rectangle2D bounds;
    private Color color;
    private UUID groupId;
    private boolean dirty;
    /** ポップアップノート（PDFの /Contents。ハイライト・図形用・改修）。 */
    private String popupNote = "";
    /** 作成者名（PDFの /T。オブジェクト生成時に設定・改修）。 */
    private String author = "";
    private final List<Runnable> changeListeners = new ArrayList<>(2);

    protected PdfAnnotationObject(PDAnnotation original, Rectangle2D bounds, Color color) {
        this.id = UUID.randomUUID();
        this.original = original;
        this.bounds = bounds;
        this.color = color;
        this.dirty = (original == null);
    }

    /** この注釈のPDF上のSubtype名を返す。 */
    public abstract String getSubtype();

    public UUID getId() {
        return id;
    }

    /** 元PDFから読み込んだ annotation。未編集時の温存に用いる。 */
    public Optional<PDAnnotation> getOriginal() {
        return Optional.ofNullable(original);
    }

    /** 元の annotation を設定する（保存後の再紐付け）。 */
    public void setOriginal(PDAnnotation annotation) {
        if (original == null && annotation != null) {
            this.original = annotation;
            bindOriginal(annotation);
        }
    }

    /**
     * 保存後の annotation 再紐付け。サブクラスが annotation の追加属性を
     * 設定する必要がある場合はオーバーライドする。
     */
    protected void bindOriginal(PDAnnotation annotation) {
        // デフォルトでは追加の属性紐付けは不要
    }

    /** モデル変更の通知（Viewのノード更新用）。 */
    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    public void removeChangeListener(Runnable listener) {
        changeListeners.remove(listener);
    }

    /** モデルに変更があったことを通知する（Viewがノードを再構築する）。 */
    public void fireChange() {
        for (Runnable listener : new ArrayList<>(changeListeners)) {
            listener.run();
        }
    }

    /** PDFユーザー空間での外接矩形。 */
    public Rectangle2D getBounds() {
        return bounds;
    }

    public void setBounds(Rectangle2D bounds) {
        this.bounds = bounds;
        markDirty();
    }

    /** 矩形を移動する（幅高さを維持）。 */
    public void translate(double dx, double dy) {
        bounds = new Rectangle2D(bounds.getMinX() + dx, bounds.getMinY() + dy,
                bounds.getWidth(), bounds.getHeight());
        markDirty();
    }

    public Color getColor() {
        return color;
    }

    public void setColor(Color color) {
        this.color = color;
        markDirty();
    }

    /** グループ（AnnotationGroup）のID。単体注釈では empty。 */
    public Optional<UUID> getGroupId() {
        return Optional.ofNullable(groupId);
    }

    public void setGroupId(UUID groupId) {
        this.groupId = groupId;
    }

    /** 保存時に appearance stream を再生成して書き込む必要があるか。 */
    public boolean isDirty() {
        return dirty;
    }

    public void markDirty() {
        this.dirty = true;
        fireChange();
    }

    /** 保存完了時に呼び出す。 */
    public void markClean() {
        this.dirty = false;
    }

    /**
     * 編集用の複製を作る（改修: コンテキストメニュー「複製」用）。
     *
     * <p>複製は original=null（新規 annotation として保存される）、groupId=null
     * （グループには参加しない）、位置は元と同一。呼び出し側で translate
     * して配置する。複製できない（編集不可の）annotation は null を返す。</p>
     */
    public final PdfAnnotationObject copy() {
        PdfAnnotationObject copy = copyInternal();
        if (copy != null) {
            copy.popupNote = popupNote;
            copy.author = author;
        }
        return copy;
    }

    /** サブクラスが編集用の複製を生成する。{@link #copy()} がポップアップノートを引き継ぐ。 */
    protected PdfAnnotationObject copyInternal() {
        return null;
    }

    /** ポップアップノート（PDFの /Contents）。 */
    public String getPopupNote() {
        return popupNote;
    }

    /** ポップアップノートを設定する（編集。dirty になる）。 */
    public void setPopupNote(String note) {
        String next = note == null ? "" : note;
        if (!next.equals(popupNote)) {
            popupNote = next;
            markDirty();
        }
    }

    /** 読込時のポップアップノート初期化（dirty にしない）。 */
    public void initPopupNote(String note) {
        popupNote = note == null ? "" : note;
    }

    /** 作成者名（PDFの /T）。 */
    public String getAuthor() {
        return author;
    }

    /** 作成者名を設定する（dirty になる）。 */
    public void setAuthor(String author) {
        String next = author == null ? "" : author;
        if (!next.equals(this.author)) {
            this.author = next;
            markDirty();
        }
    }

    /** 読込・生成時の作成者名初期化（dirty にしない）。 */
    public void initAuthor(String author) {
        this.author = author == null ? "" : author;
    }

    /**
     * 指定の複製（作業前スナップショット）と同じ状態か（改修）。
     *
     * <p>Undo で元の状態に戻った annotation を作業一覧から除外するために使う。
     * dirty フラグは比較せず、表示・保存に影響する値のみを比較する。</p>
     */
    public boolean sameState(PdfAnnotationObject other) {
        if (other == null || getClass() != other.getClass()) {
            return false;
        }
        return sameRect(bounds, other.bounds)
                && Objects.equals(color, other.color)
                && Objects.equals(groupId, other.groupId)
                && Objects.equals(popupNote, other.popupNote)
                && Objects.equals(author, other.author);
    }

    /** 矩形の値がほぼ同じか（浮動小数の誤差を許容）。 */
    protected static boolean sameRect(Rectangle2D a, Rectangle2D b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return same(a.getMinX(), b.getMinX()) && same(a.getMinY(), b.getMinY())
                && same(a.getWidth(), b.getWidth()) && same(a.getHeight(), b.getHeight());
    }

    /** 値がほぼ同じか（浮動小数の誤差を許容）。 */
    protected static boolean same(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }
}
