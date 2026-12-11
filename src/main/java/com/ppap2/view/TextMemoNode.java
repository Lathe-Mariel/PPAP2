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

package com.ppap2.view;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;

import com.ppap2.adapter.UnsupportedAppearanceRenderer;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.viewmodel.AnnotationViewModel;
import com.ppap2.viewmodel.ToolPanelViewModel;
import com.ppap2.viewmodel.ToolType;

import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

/**
 * テキストメモ（Subtype=FreeText）。本文をPDF上に常時表示する。
 * ダブルクリックでその場にエディタを開き、確定時に1 Undo（仕様24）。
 *
 * <p>改修: インライン編集は別ウィンドウのような枠を表示せず、PDF上の描画状態
 * （塗りつぶし・境界線・フォント・色）のまま入力できるようにする。編集中は
 * 選択状態を示す矩形と入力カーソルだけを表示する。バウンディングボックスの
 * 4隅にハンドルを付け、ドラッグで拡縮できる（確定時に1 Undo）。</p>
 */
public final class TextMemoNode extends AnnotationNode {

    /** 編集ボックス拡縮の最小サイズ（表示空間pt）。 */
    private static final double MIN_EDIT_SIZE = 20;
    /** 点線の選択矩形とハンドルの間隔（表示空間pt・改修）。 */
    private static final double HANDLE_GAP = 1;

    private final Text text = new Text();
    /** 塗りつぶし色の背景矩形（カラーなしのときは非表示・改修）。 */
    private final Rectangle fillRect = new Rectangle();
    /** 境界線の矩形（カラーなしのときは非表示・改修）。 */
    private final Rectangle borderRect = new Rectangle();
    /** 境界線の幅（表示空間pt）。 */
    private static final double BORDER_WIDTH = 1;

    /**
     * Acrobat 等が生成した appearance stream をラスタライズする（改修）。
     * 未編集のテキストメモはこの画像を表示し、Acrobat Reader と同じ見た目にする。
     */
    private static final UnsupportedAppearanceRenderer APPEARANCE_RENDERER =
            new UnsupportedAppearanceRenderer();
    /** appearance 画像の描画倍率。ページラスタの最大倍率（4倍）に合わせる。 */
    private static final float APPEARANCE_RENDER_SCALE = 4f;

    /** appearance stream 画像（あれば本文 Text の代わりに表示）。 */
    private final ImageView appearanceView = new ImageView();
    private Image appearanceImage;
    /** 画像生成時の見た目（内容・スタイル・表示サイズ）。変化したら自前描画へ戻す。 */
    private String appearanceSignature;
    /** 画像生成時の appearance stream。保存で再生成されたら古い画像を使わない。 */
    private COSStream appearanceStream;
    private TextArea editor;
    /** 編集中の拡縮ハンドル（4隅）。 */
    private final Map<ResizeHandle, Rectangle> editHandles = new EnumMap<>(ResizeHandle.class);
    /** 拡縮ドラッグ中のハンドル（null = ドラッグ中でない）。 */
    private ResizeHandle resizingHandle;
    /** 拡縮ドラッグ開始時のユーザー空間 bounds（Undo 用）。 */
    private Rectangle2D resizeOriginalUser;
    /** 拡縮ハンドル押下位置と枠の角との差（表示空間・改修）。 */
    private Point2D editResizeOffset = new Point2D(0, 0);
    /** 編集セッションの ViewModel（確定・拡縮の Undo 登録用）。 */
    private AnnotationViewModel editVm;
    /** テキストツールで新規作成した直後の編集か（ESC で空なら削除・改修）。 */
    private boolean newDraft;
    /** エディタを置いている恒等変換の親（シーンルート）。 */
    private Pane editHost;
    /** 新規ドラフト編集中にツール切り替えを監視するツールパネル（改修）。 */
    private ToolPanelViewModel toolPanel;
    /** ツール切り替え時に未入力の新規ドラフトを破棄するリスナ（改修）。 */
    private ChangeListener<ToolType> toolListener;
    /** 上記リスナの弱参照版（ツールパネルへ登録する・改修）。 */
    private WeakChangeListener<ToolType> toolWeakListener;
    /** 選択中に表示するリサイズハンドル（4隅・改修）。 */
    private final Map<ResizeHandle, Rectangle> resizeHandles = new EnumMap<>(ResizeHandle.class);
    /** 選択中か（ハンドルの表示切替用）。 */
    private boolean selected;
    /**
     * 編集開始時の選択矩形の基準（改修）。
     * 編集で本文を隠すとコンテンツの外接矩形が変わるため、選択時の位置を保つ。
     */
    private Bounds frozenSelectionBounds;
    /** この編集セッションで拡縮ハンドルに触れたか（改修: 自動調整の条件）。 */
    private boolean handlesTouched;

    public TextMemoNode(TextMemoAnnotation model, PdfPage page) {
        super(model, page);
        text.getStyleClass().add("memo-text");
        // 改修: 塗りつぶし色・境界線色を本文の下に描く
        fillRect.getStyleClass().add("memo-fill");
        fillRect.setMouseTransparent(true);
        borderRect.getStyleClass().add("memo-border");
        borderRect.setFill(null);
        borderRect.setStrokeWidth(BORDER_WIDTH);
        borderRect.setMouseTransparent(true);
        appearanceView.setPreserveRatio(false);
        appearanceView.setSmooth(true);
        appearanceView.setVisible(false);
        content.getChildren().addAll(fillRect, borderRect, text, appearanceView);
        // 改修: 未編集のテキストメモは Acrobat 等の appearance stream を画像で表示する
        loadAppearance(getModel());
        // 改修: 選択中に4隅へリサイズハンドルを表示し、ドラッグで表示領域を拡縮
        for (ResizeHandle position : ResizeHandle.values()) {
            createResizeHandle(position);
        }
        updateView();
    }

    /** appearance stream を読み込み、画像として表示できるようにする（改修）。 */
    private void loadAppearance(TextMemoAnnotation memo) {
        // 変更済みのモデルに古い appearance を当てない（未編集のときだけ画像表示）
        if (memo.isDirty()) {
            return;
        }
        PDAnnotation original = memo.getOriginal().orElse(null);
        if (original == null) {
            return;
        }
        COSStream stream = appearanceStreamOf(memo);
        if (stream == null) {
            return;
        }
        Image image;
        PdfDocument owner = page.getOwner();
        if (owner != null) {
            owner.getLock().lock();
            try {
                image = APPEARANCE_RENDERER.render(original, page.getRotation(),
                        APPEARANCE_RENDER_SCALE);
            } finally {
                owner.getLock().unlock();
            }
        } else {
            image = APPEARANCE_RENDERER.render(original, page.getRotation(),
                    APPEARANCE_RENDER_SCALE);
        }
        if (image == null) {
            return;
        }
        appearanceImage = image;
        appearanceSignature = appearanceSignatureOf(memo, page.getRotation());
        appearanceStream = stream;
        appearanceView.setImage(image);
    }

    /** 通常 appearance のストリーム（無い・サブ辞書の場合は null）。 */
    private static COSStream appearanceStreamOf(TextMemoAnnotation memo) {
        return memo.getOriginal().map(annotation -> {
            PDAppearanceDictionary appearance = annotation.getAppearance();
            if (appearance == null || appearance.getNormalAppearance() == null
                    || !appearance.getNormalAppearance().isStream()) {
                return null;
            }
            return appearance.getNormalAppearance().getAppearanceStream().getCOSObject();
        }).orElse(null);
    }

    /**
     * appearance 画像がそのまま使えるかの判定に使う見た目のスナップショット（改修）。
     * テキスト・フォント・色・不透明度・回転・表示サイズが変わったら自前描画へ戻す。
     * 位置（移動）だけの変更では画像を使い続ける。
     */
    private static String appearanceSignatureOf(TextMemoAnnotation memo, int pageRotation) {
        Rectangle2D b = memo.getBounds();
        return memo.getText() + '\u0000' + memo.getFontFamily() + '\u0000'
                + memo.getFontSize() + '\u0000' + memo.getRotation() + '\u0000'
                + memo.getColor() + '\u0000' + memo.getFillColor() + '\u0000'
                + memo.getBorderColor() + '\u0000' + memo.getBorderStyle() + '\u0000'
                + memo.getOpacity() + '\u0000' + memo.getLineSpacing() + '\u0000'
                + b.getWidth() + 'x' + b.getHeight() + '\u0000' + pageRotation;
    }

    /** リサイズハンドルを1つ生成する（プレス時にコントローラへ横流しする）。 */
    private void createResizeHandle(ResizeHandle position) {
        Rectangle handle = new Rectangle(HANDLE_SIZE, HANDLE_SIZE);
        handle.getStyleClass().add("resize-handle");
        handle.setCursor(position.cursor());
        handle.setVisible(false);
        // 未選択のときはハンドルを透過し、下のページ操作を邪魔しない
        handle.setMouseTransparent(true);
        handle.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            InteractionHandler handler = getInteractionHandler();
            if (handler != null && handler.resizeStarted(getModel(), this, position, e)) {
                e.consume();
            }
        });
        resizeHandles.put(position, handle);
        // 選択矩形（content）の外側へ配置するため、ノード直下に置く（改修）
        getChildren().add(handle);
    }

    @Override
    public TextMemoAnnotation getModel() {
        return (TextMemoAnnotation) super.getModel();
    }

    @Override
    protected void layoutFromModel() {
        TextMemoAnnotation memo = getModel();
        Rectangle2D d = displayBounds();
        boolean sideways = memo.getRotation() == 90 || memo.getRotation() == 270;
        boolean editing = editor != null;

        // 改修: 未編集（見た目が読み込み時と同じ）のテキストメモは、Acrobat 等の
        // appearance stream を画像でそのまま表示する。保存で appearance が
        // 再生成された場合は新しい appearance を読み直す。
        if (appearanceImage != null && appearanceStream != appearanceStreamOf(memo)) {
            appearanceImage = null;
            appearanceStream = null;
            appearanceView.setImage(null);
            loadAppearance(memo);
        }
        boolean showAppearance = appearanceImage != null && !editing
                && Objects.equals(appearanceSignature,
                        appearanceSignatureOf(memo, page.getRotation()));

        // 改修: 塗りつぶし色・境界線色・不透明度
        fillRect.setX(d.getMinX());
        fillRect.setY(d.getMinY());
        fillRect.setWidth(d.getWidth());
        fillRect.setHeight(d.getHeight());
        fillRect.setFill(memo.getFillColor());
        borderRect.setX(d.getMinX() + BORDER_WIDTH / 2);
        borderRect.setY(d.getMinY() + BORDER_WIDTH / 2);
        borderRect.setWidth(Math.max(0, d.getWidth() - BORDER_WIDTH));
        borderRect.setHeight(Math.max(0, d.getHeight() - BORDER_WIDTH));
        // 改修: 境界線は色＋スタイル両方が設定されたときだけ描く
        // （境界線なし・カラーなしは stroke=null で非表示）。スタイルで鎖線等を描く。
        TextMemoAnnotation.BorderStyle style = memo.getBorderStyle();
        boolean bordered = memo.getBorderColor() != null
                && style != TextMemoAnnotation.BorderStyle.NONE;
        borderRect.setStroke(bordered ? memo.getBorderColor() : null);
        borderRect.getStrokeDashArray().clear();
        if (bordered) {
            for (float dash : style.getDashPattern()) {
                borderRect.getStrokeDashArray().add((double) dash);
            }
        }
        content.setOpacity(showAppearance ? 1.0 : memo.getOpacity());

        text.setText(memo.getText().isEmpty() ? "" : memo.getText());
        text.setFont(Font.font(displayFontFamily(memo.getFontFamily()), memo.getFontSize()));
        // 改修: 行間。JavaFX の既定行高（≒フォントサイズ×1.2）に不足分を加える
        double extraLineSpacing = memo.getFontSize() * (memo.getLineSpacing() - 1.2);
        text.setLineSpacing(Math.max(0, extraLineSpacing));
        text.setWrappingWidth(Math.max(8, sideways ? d.getHeight() : d.getWidth()));
        text.setFill(memo.getColor());
        text.setRotate(memo.getRotation());

        double naturalH = text.getLayoutBounds().getHeight();
        if (Math.floorMod(memo.getRotation(), 360) == 0) {
            // 改修: 回転なしは本文ブロックを枠の中心に置く。
            double maxLine = maxExplicitLineWidth(memo.getText(), text.getFont());
            double blockW = Math.min(d.getWidth(), maxLine);
            double x = d.getMinX() + Math.max(0, (d.getWidth() - blockW) / 2);
            double y = d.getMinY() + Math.max(0, (d.getHeight() - naturalH) / 2);
            text.relocate(x, y);
        } else {
            double naturalW = text.getLayoutBounds().getWidth();
            double cx = d.getMinX() + d.getWidth() / 2;
            double cy = d.getMinY() + d.getHeight() / 2;
            text.relocate(cx - naturalW / 2, cy - naturalH / 2);
        }

        // 改修: appearance 画像があるときは、塗り・枠・本文の代わりに画像を表示する
        appearanceView.setVisible(showAppearance);
        if (showAppearance) {
            appearanceView.setX(d.getMinX());
            appearanceView.setY(d.getMinY());
            appearanceView.setFitWidth(Math.max(1, d.getWidth()));
            appearanceView.setFitHeight(Math.max(1, d.getHeight()));
        }
        fillRect.setVisible(!showAppearance);
        borderRect.setVisible(!showAppearance);
        text.setVisible(!showAppearance && !editing);

        // リサイズハンドルを点線の選択矩形に重ならない外側へ配置する（改修）
        layoutHandles(resizeHandles);

        // 編集中はエディタとハンドルも bounds に追従させる（拡縮のライブ反映）
        if (editor != null) {
            layoutEditingOverlay();
        }
    }

    /** 選択状態の変化でリサイズハンドルの表示を切り替える。 */
    @Override
    protected void onSelectionChanged(boolean selected) {
        this.selected = selected;
        updateResizeHandlesVisibility();
    }

    /**
     * テキストメモの選択矩形は、ハンドルを外側へ置く前と同じ広さに保つ（改修）。
     * 以前はハンドル（8pt）の半分がコンテンツの外側にあったため、その分を加える。
     */
    @Override
    protected double selectionMargin() {
        return SELECTION_MARGIN + HANDLE_SIZE / 2;
    }

    /**
     * 選択矩形・ハンドルの基準をオブジェクトの矩形（モデルの表示 bounds）にする（改修）。
     *
     * <p>塗り・境界線が無いテキストメモではコンテンツの外接矩形が本文だけになり、
     * 枠全体より小さくなる。ハンドルを枠の四隅に置き、ドラッグで枠サイズを
     * 正しく調整できるよう、常にモデルの表示矩形を基準にする。編集開始時の
     * 位置は {@link #frozenSelectionBounds} で保つ。</p>
     */
    @Override
    protected Bounds selectionBounds() {
        if (editor != null && frozenSelectionBounds != null) {
            return frozenSelectionBounds;
        }
        Rectangle2D d = displayBounds();
        return new BoundingBox(d.getMinX(), d.getMinY(), d.getWidth(), d.getHeight());
    }

    /** リサイズハンドルは「選択中 かつ 編集中でない」ときだけ表示・操作可能にする。 */
    private void updateResizeHandlesVisibility() {
        boolean usable = selected && editor == null;
        for (Rectangle handle : resizeHandles.values()) {
            handle.setVisible(usable);
            handle.setMouseTransparent(!usable);
        }
    }

    /** モデルのフォント外観名をJavaFXフォントファミリへ変換する。 */
    static String displayFontFamily(String family) {
        return TextMemoAnnotation.FONT_MINCHO.equals(family) ? "Yu Mincho" : "Yu Gothic";
    }

    /** その場編集を開始する（確定 = 1 Undo）。 */
    public void startEdit(AnnotationViewModel vm) {
        startEdit(vm, false);
    }

    /**
     * 作成直後・Select ツールでの編集で共用するインライン入力エリア（改修）。
     *
     * <p>背景・枠を持たず、PDF上の描画状態（フォント・色・塗り・境界線）に
     * 重ねて表示する。入力カーソルとテキスト選択だけが見える。</p>
     */
    private static TextArea createEditor(TextMemoAnnotation memo) {
        TextArea area = new TextArea(memo.getText());
        area.getStyleClass().add("memo-editor");
        area.setWrapText(true);
        area.setManaged(false);
        area.setStyle("-fx-text-fill: " + colorWeb(memo.getColor()) + ";");
        return area;
    }

    /**
     * その場編集を開始する。
     *
     * @param newDraft テキストツールで新規作成した直後の編集か（改修）。
     *                 この場合、未入力のまま ESC で取り消すとオブジェクトごと削除する。
     */
    public void startEdit(AnnotationViewModel vm, boolean newDraft) {
        startEdit(vm, newDraft, null);
    }

    /**
     * その場編集を開始する。
     *
     * @param newDraft テキストツールで新規作成した直後の編集か（改修）。
     *                 この場合、未入力のまま ESC で取り消すとオブジェクトごと削除する。
     * @param tools     新規ドラフト中にツール切り替えを監視するツールパネル（改修）。
     *                  他のツールへ切り替えたとき、未入力ならドラフトを破棄する。
     */
    public void startEdit(AnnotationViewModel vm, boolean newDraft, ToolPanelViewModel tools) {
        if (editor != null) {
            editor.requestFocus();
            return;
        }
        // エディタはシーンルート直下に置くため、ルートが Pane でなければ編集できない
        if (getScene() == null || !(getScene().getRoot() instanceof Pane pane)) {
            return;
        }
        TextMemoAnnotation memo = getModel();
        editVm = vm;
        editHost = pane;
        this.newDraft = newDraft;
        toolPanel = tools;
        // 選択時に表示されている矩形・ハンドルの基準を保存する（改修）。
        // この後に本文・appearance を隠しても、編集中はこの位置を使う。
        frozenSelectionBounds = selectionBounds();
        handlesTouched = false;

        // 作成直後の入力と Select ツールでの編集で、同じ入力エリアを使う（改修）
        editor = createEditor(memo);

        // 4隅に拡縮ハンドル
        for (ResizeHandle position : ResizeHandle.values()) {
            Rectangle handle = createEditHandle(position);
            editHandles.put(position, handle);
            // 選択矩形（content）の外側へ配置するため、ノード直下に置く（改修）
            getChildren().add(handle);
        }

        // 改修: エディタはズーム等の変換を持つノード階層の外（シーンのルート直下）に置く。
        // 変換付きノード内では Windows IME の変換中文字列（コンポジション窓）の
        // 表示位置がずれて画面の端などに飛ぶため、日本語入力をインラインにするには
        // 恒等変換の階層で描く必要がある。位置・サイズは layoutEditingOverlay で
        // シーン座標に変換して合わせる。
        editHost.getChildren().add(editor);
        // 編集中はモデル本文の Text と appearance 画像を隠す（透過エディタとの二重表示を防ぐ）
        appearanceView.setVisible(false);
        fillRect.setVisible(true);
        borderRect.setVisible(true);
        text.setVisible(false);
        content.setOpacity(getModel().getOpacity());
        // 編集中は選択用ハンドルを隠す（編集用ハンドルと重ならないように）
        updateResizeHandlesVisibility();
        // 改修: 日本語IMEの未確定文字列（コンポジション）をインライン表示する
        // （TextArea は入力メソッドイベントを自前処理しないため、標準では
        // Windows のネイティブ変換窓が画面左上に出てしまう）。
        InlineImeSupport.install(editor);
        layoutEditingOverlay();

        editor.requestFocus();
        editor.selectEnd();

        editor.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && e.isControlDown()) {
                commitEdit(vm);
                e.consume();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                handleEscape();
                e.consume();
            }
        });
        editor.focusedProperty().addListener((o, ov, nv) -> {
            if (!nv && editor != null) {
                commitEdit(vm);
            }
        });
        // 入力に合わせて本文を矩形の中心に保つ（改修）
        editor.textProperty().addListener((o, ov, nv) -> {
            if (editor != null) {
                layoutEditingOverlay();
            }
        });
        // 改修: 未入力の新規ドラフト中に他のツールへ切り替えたら、生成した
        // テキストボックスを破棄する（入力済みなら確定して残す）。
        if (newDraft && tools != null) {
            toolListener = (o, ov, nv) -> {
                if (editor == null || nv == null) {
                    return;
                }
                if (editor.getText().isEmpty()) {
                    cancelNewDraft();
                } else {
                    commitEdit(editVm);
                }
            };
            toolWeakListener = new WeakChangeListener<>(toolListener);
            tools.selectedToolProperty().addListener(toolWeakListener);
        }
    }

    /** 編集中のUI（エディタ・ハンドル）を表示バウンディングボックスへ配置する。
     * エディタはシーン直下のため、ノードの表示座標を localToScene でシーン座標へ
     * 変換し、フォントサイズも実効ズーム倍率で伸ばす。 */
    private void layoutEditingOverlay() {
        TextMemoAnnotation memo = getModel();
        Rectangle2D d = displayBounds();
        Bounds sceneBounds = localToScene(new BoundingBox(
                d.getMinX(), d.getMinY(), d.getWidth(), d.getHeight()));
        if (sceneBounds != null) {
            double zoom = getLocalToSceneTransform().getMxx();
            if (zoom <= 0) {
                zoom = 1;
            }
            boolean sideways = memo.getRotation() == 90 || memo.getRotation() == 270;
            // 回転時はエディタを中心の周りに回転させるため縦横を入れ替えて中心を保つ
            double w = sideways ? sceneBounds.getHeight() : sceneBounds.getWidth();
            double h = sideways ? sceneBounds.getWidth() : sceneBounds.getHeight();
            double cx = sceneBounds.getMinX() + sceneBounds.getWidth() / 2;
            double cy = sceneBounds.getMinY() + sceneBounds.getHeight() / 2;
            editor.setFont(Font.font(displayFontFamily(memo.getFontFamily()),
                    Math.max(6, memo.getFontSize() * (float) zoom)));
            editor.setRotate(memo.getRotation());
            // 描画状態と同じ不透明度で入力する（透過メモでも見た目を揃える・改修）
            editor.setOpacity(memo.getOpacity());
            double editorW = Math.max(60, w);
            double editorH = Math.max(18, h);
            editor.resizeRelocate(cx - w / 2, cy - h / 2, editorW, editorH);
            centerEditorText(editorW, editorH);
        }

        // ハンドルはノード内（表示空間）に、点線矩形に重ならない外側へ配置する
        layoutHandles(editHandles);
    }

    /**
     * 編集中のエディタ内で本文ブロックを矩形の中心に置く（改修）。
     *
     * <p>TextArea の内容は左上基準のため、本文の実寸（折り返し後の高さと
     * 最長行の幅）に合わせた余白を四方に取り、描画状態の中央揃えに合わせる。</p>
     */
    private void centerEditorText(double width, double height) {
        if (editor == null) {
            return;
        }
        String value = editor.getText() == null ? "" : editor.getText();
        Font font = editor.getFont();
        double maxLine = maxExplicitLineWidth(value, font);
        double blockW = Math.max(8, Math.min(width, maxLine));
        Text measure = new Text(value);
        measure.setFont(font);
        measure.setWrappingWidth(Math.max(8, blockW));
        double blockH = measure.getLayoutBounds().getHeight();
        double padX = Math.max(0, (width - blockW) / 2);
        double padY = Math.max(0, (height - blockH) / 2);
        // 左だけ余白を取る: 内容幅が本文幅より十分広くなり、余白による
        // 意図しない折り返しを避けつつ、本文ブロックを左右中央に置ける（改修）
        editor.setStyle("-fx-text-fill: " + colorWeb(getModel().getColor())
                + "; -fx-padding: " + padY + " 0 " + padY + " " + padX + ";");
    }

    /**
     * 4隅のハンドルを、点線の選択矩形（選択基準±{@link #selectionMargin()}）に
     * 重ならない外側へ配置する（改修）。
     */
    private void layoutHandles(Map<ResizeHandle, Rectangle> handles) {
        Bounds b = selectionBounds();
        double minX = b.getMinX();
        double minY = b.getMinY();
        double maxX = b.getMaxX();
        double maxY = b.getMaxY();
        double margin = selectionMargin();
        double outerLeft = minX - margin - HANDLE_GAP;
        double outerTop = minY - margin - HANDLE_GAP;
        double outerRight = maxX + margin + HANDLE_GAP;
        double outerBottom = maxY + margin + HANDLE_GAP;
        for (Map.Entry<ResizeHandle, Rectangle> entry : handles.entrySet()) {
            ResizeHandle position = entry.getKey();
            Rectangle handle = entry.getValue();
            boolean left = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.BOTTOM_LEFT;
            boolean top = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.TOP_RIGHT;
            handle.setX(left ? outerLeft - HANDLE_SIZE : outerRight);
            handle.setY(top ? outerTop - HANDLE_SIZE : outerBottom);
        }
    }

    /** 拡縮ハンドルを1つ生成する（プレス〜リリースでバウンディングボックスを拡縮）。 */
    private Rectangle createEditHandle(ResizeHandle position) {
        Rectangle handle = new Rectangle(HANDLE_SIZE, HANDLE_SIZE);
        handle.getStyleClass().add("resize-handle");
        handle.setCursor(position.cursor());
        handle.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (editor == null) {
                return;
            }
            resizingHandle = position;
            resizeOriginalUser = getModel().getBounds();
            // ハンドルは枠の角より外側にあるため、押下位置と角との差を保持する（改修）
            Point2D mouse = sceneToLocal(e.getSceneX(), e.getSceneY());
            Rectangle2D d = displayBounds();
            boolean left = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.BOTTOM_LEFT;
            boolean top = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.TOP_RIGHT;
            double cx = left ? d.getMinX() : d.getMaxX();
            double cy = top ? d.getMinY() : d.getMaxY();
            editResizeOffset = mouse.subtract(new Point2D(cx, cy));
            // ハンドルを触ったら、確定時のサイズ自動調整は行わない（改修）
            handlesTouched = true;
            // 拡縮を始めたら、固定していた選択基準を解除して新しい枠に追従させる
            frozenSelectionBounds = null;
            e.consume();
        });
        handle.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            if (resizingHandle != position) {
                return;
            }
            resizeEditingBox(e);
            e.consume();
        });
        handle.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (resizingHandle != position) {
                return;
            }
            resizingHandle = null;
            editResizeOffset = new Point2D(0, 0);
            if (resizeOriginalUser != null) {
                Rectangle2D original = resizeOriginalUser;
                resizeOriginalUser = null;
                // 改修: 新規作成中は確定時の「追加」Undo が最終サイズを含むため、
                // 別途リサイズを履歴へ登録しない（未入力で ESC 取り消し時に
                // 取り残された履歴が残らないようにする）
                if (!newDraft && editVm != null) {
                    editVm.commitResize(getModel(), original);
                }
            }
            e.consume();
        });
        return handle;
    }

    /** 拡縮ドラッグ中: 対角（アンカー）を固定してバウンディングボックスをマウスへ追従させる。 */
    private void resizeEditingBox(MouseEvent e) {
        // ノードの座標系は表示空間のため sceneToLocal でそのまま表示座標が得られる。
        // ハンドルは角の外側にあるため、押下時のオフセットを除いて枠の角を追従させる。
        Point2D mouse = sceneToLocal(e.getSceneX(), e.getSceneY())
                .subtract(editResizeOffset);
        Rectangle2D d = displayBounds();
        boolean left = resizingHandle == ResizeHandle.TOP_LEFT
                || resizingHandle == ResizeHandle.BOTTOM_LEFT;
        boolean top = resizingHandle == ResizeHandle.TOP_LEFT
                || resizingHandle == ResizeHandle.TOP_RIGHT;
        double ax = left ? d.getMaxX() : d.getMinX();
        double ay = top ? d.getMaxY() : d.getMinY();
        double w = Math.max(MIN_EDIT_SIZE, Math.abs(mouse.getX() - ax));
        double h = Math.max(MIN_EDIT_SIZE, Math.abs(mouse.getY() - ay));
        double x = mouse.getX() < ax ? ax - w : ax;
        double y = mouse.getY() < ay ? ay - h : ay;
        editVm.resizeDirect(getModel(),
                PageCoordinateMapper.rectToUser(new Rectangle2D(x, y, w, h), page));
        // モデル変更で updateView → layoutFromModel が走り、エディタ・鎖線枠も追従する
    }

    /** JavaFX Color を CSS の #rrggbb 形式へ変換する。 */
    private static String colorWeb(javafx.scene.paint.Color color) {
        return String.format("#%02x%02x%02x",
                (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255),
                (int) Math.round(color.getBlue() * 255));
    }

    /**
     * ESC: 新規作成直後で未入力ならオブジェクトごと削除する（改修）。
     * 入力済みなら入力内容を確定し、既存メモの編集では従来どおり編集をキャンセルする。
     */
    private void handleEscape() {
        if (editor == null) {
            return;
        }
        if (!newDraft) {
            cancelEdit();
            return;
        }
        if (editor.getText().isEmpty()) {
            cancelNewDraft();
        } else {
            // 入力内容を失わないよう、新規作成の ESC は確定として扱う
            commitEdit(editVm);
        }
    }

    /** 新規作成中の空のテキストメモを、Undo 履歴を残さず破棄する（改修）。 */
    private void cancelNewDraft() {
        TextMemoAnnotation memo = getModel();
        AnnotationViewModel vm = editVm;
        removeEditingOverlay();
        if (vm != null) {
            vm.cancelNewTextMemo(page, memo);
        }
    }

    private void commitEdit(AnnotationViewModel vm) {
        if (editor == null) {
            return;
        }
        String newText = editor.getText();
        boolean draft = newDraft;
        // 改修: 新規作成直後で何も入力していない場合は、空のテキストボックスを
        // 残さずに破棄する（空白部分のクリック・他のツールへの切り替えなど、
        // フォーカスを失ったタイミングで確定処理が呼ばれる）。
        if (draft && newText.isEmpty()) {
            cancelNewDraft();
            return;
        }
        TextMemoAnnotation memo = getModel();
        // 改修: 枠の自動調整は「テキストツールで新規作成し、かつ編集中に
        // ハンドルを触っていない」場合だけ行う。既存メモの編集や、ハンドルで
        // サイズを調整した場合は、ユーザーが決めた枠を維持する。
        Rectangle2D fitted = fittedBoundsOnCommit(memo, newText, draft, handlesTouched,
                maxWrapLength(memo));
        removeEditingOverlay();
        if (draft) {
            // 新規作成は本文を直接反映し、「追加」1 Undo としてまとめて登録する（改修）
            memo.setText(newText);
            if (fitted != null) {
                memo.setBounds(fitted);
            }
            if (vm != null) {
                vm.commitNewTextMemo(page, memo);
            }
        } else if (vm != null) {
            // 本文と（自動調整した場合の）枠を 1 Undo で登録する
            vm.changeMemoText(memo, newText, fitted);
        }
    }

    /**
     * 確定時に枠を本文へ自動調整するか（改修）。
     *
     * <p>テキストツールで新規作成したオブジェクトで、かつ編集中に拡縮ハンドルを
     * 触っていない場合だけ、本文の長さに合わせて枠を調整する。選択ツールでの
     * ダブルクリック編集や、ハンドルでサイズを調整した場合は調整しない。</p>
     *
     * @param maxWrap 折り返し幅の上限（ページ内で取れる幅）
     * @return 調整後の枠。調整しない場合は null
     */
    static Rectangle2D fittedBoundsOnCommit(TextMemoAnnotation memo, String newText,
            boolean newDraft, boolean handlesTouched, double maxWrap) {
        if (!newDraft || handlesTouched) {
            return null;
        }
        if (newText == null || newText.isBlank()
                || Objects.equals(memo.getText(), newText)) {
            return null;
        }
        return autoFittedBounds(memo, newText, maxWrap);
    }

    /** 回転に応じた「折り返し幅の寸法」がページ内で取れる最大値（改修）。 */
    private double maxWrapLength(TextMemoAnnotation memo) {
        Rectangle2D b = memo.getBounds();
        int rotation = Math.floorMod(memo.getRotation(), 360) / 90 * 90;
        boolean sideways = rotation == 90 || rotation == 270;
        float left = page.getCropBoxX();
        float bottom = page.getCropBoxY();
        float right = left + page.getWidth();
        float top = bottom + page.getHeight();
        double cx = b.getMinX() + b.getWidth() / 2;
        double cy = b.getMinY() + b.getHeight() / 2;
        // 枠は本文を中心に保ったまま伸縮するため、中心から左右（上下）の
        // 狭い方の2倍をページ内で取れる最大幅とする（改修）
        double available = sideways
                ? 2 * Math.min(cy - bottom, top - cy)
                : 2 * Math.min(cx - left, right - cx);
        return Math.max(MIN_EDIT_SIZE, available);
    }

    /**
     * 本文に合わせた枠サイズを、折り返し幅の上限 {@code maxWrap} で計算する（改修）。
     *
     * <p>幅・高さの両方を本文に合わせる。折り返し幅（回転0/180度は枠の幅、
     * 90/270度は枠の高さ）は「明示行の最長幅」に合わせて伸縮し、もう一方の寸法は
     * その幅で折り返した行数に応じた長さにする。伸縮できる範囲はページ内に収まる
     * 幅までで、それを超える本文は折り返して高さ（90/270度は幅）が伸びる。
     * 枠の中心は変えず、本文が枠の中心に来るように伸縮する。</p>
     */
    static Rectangle2D autoFittedBounds(TextMemoAnnotation memo, String newText,
            double maxWrap) {
        Rectangle2D b = memo.getBounds();
        int rotation = Math.floorMod(memo.getRotation(), 360) / 90 * 90;
        boolean sideways = rotation == 90 || rotation == 270;
        Font font = Font.font(displayFontFamily(memo.getFontFamily()),
                memo.getFontSize());
        double extraLineSpacing = memo.getFontSize() * (memo.getLineSpacing() - 1.2);

        // 1) 折り返し幅の寸法を、改行区切りの最長行に合わせて伸縮する
        double natural = maxExplicitLineWidth(
                newText.replace("\r\n", "\n").replace('\r', '\n'), font);
        double wrap = natural > 0
                // 0.5pt の余裕を持たせ、丸め誤差で意図しない折り返しが起きないようにする
                ? Math.max(MIN_EDIT_SIZE, Math.min(maxWrap, natural + 0.5))
                : (sideways ? b.getHeight() : b.getWidth());

        // 2) 折り返し後の行の長さ（画面上の Text と同じレイアウトで測る）
        Text measure = new Text(newText);
        measure.setFont(font);
        measure.setLineSpacing(Math.max(0, extraLineSpacing));
        measure.setWrappingWidth(Math.max(8, wrap));
        double extent = Math.max(MIN_EDIT_SIZE, measure.getLayoutBounds().getHeight());

        double boxWidth = sideways ? extent : wrap;
        double boxHeight = sideways ? wrap : extent;
        // 本文を枠の中心に保ったまま伸縮する（中心固定）
        double cx = b.getMinX() + b.getWidth() / 2;
        double cy = b.getMinY() + b.getHeight() / 2;
        return new Rectangle2D(cx - boxWidth / 2, cy - boxHeight / 2,
                boxWidth, boxHeight);
    }

    /** 改行区切りの各行のうち最も広い幅を返す（改修）。 */
    private static double maxExplicitLineWidth(String text, Font font) {
        double max = 0;
        for (String line : text.split("\n", -1)) {
            Text measure = new Text(line);
            measure.setFont(font);
            max = Math.max(max, measure.getLayoutBounds().getWidth());
        }
        return max;
    }

    private void cancelEdit() {
        if (editor == null) {
            return;
        }
        removeEditingOverlay();
    }

    /** 編集用UI（エディタ・ハンドル）を取り除く。 */
    private void removeEditingOverlay() {
        TextArea done = editor;
        Pane host = editHost;
        editor = null;
        editHost = null;
        editVm = null;
        newDraft = false;
        frozenSelectionBounds = null;
        handlesTouched = false;
        if (toolWeakListener != null && toolPanel != null) {
            toolPanel.selectedToolProperty().removeListener(toolWeakListener);
        }
        toolWeakListener = null;
        toolListener = null;
        toolPanel = null;
        resizingHandle = null;
        resizeOriginalUser = null;
        editResizeOffset = new Point2D(0, 0);
        if (done != null && host != null) {
            host.getChildren().remove(done);
        }
        getChildren().removeAll(editHandles.values());
        editHandles.clear();
        // モデル本文／appearance 画像の表示を戻し、選択用ハンドルも戻す
        updateView();
        updateResizeHandlesVisibility();
    }

    /** 編集中か。 */
    public boolean isEditing() {
        return editor != null;
    }
}
