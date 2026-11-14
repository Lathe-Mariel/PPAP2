package com.ppap2.model;

import java.util.ArrayList;
import java.util.List;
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

    /** 校正指示グループ（AnnotationGroup）のID。単体注釈では empty。 */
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
     * （校正指示グループには参加しない）、位置は元と同一。呼び出し側で translate
     * して配置する。複製できない（編集不可の）annotation は null を返す。</p>
     */
    public PdfAnnotationObject copy() {
        return null;
    }
}
