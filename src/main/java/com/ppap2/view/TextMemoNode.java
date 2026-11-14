package com.ppap2.view;

import java.util.EnumMap;
import java.util.Map;

import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.viewmodel.AnnotationViewModel;

import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.event.EventHandler;
import javafx.scene.control.TextArea;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.InputMethodRequests;
import javafx.scene.input.InputMethodTextRun;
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
 * <p>改修: インライン編集は別ウィンドウのような枠を表示せず、入力用の
 * バウンディングボックスを鎖線で囲うだけにする。バウンディングボックスの
 * 4隅にハンドルを付け、ドラッグで拡縮できる（確定時に1 Undo）。</p>
 */
public final class TextMemoNode extends AnnotationNode {

    /** 編集ボックス拡縮の最小サイズ（表示空間pt）。 */
    private static final double MIN_EDIT_SIZE = 20;

    private final Text text = new Text();
    /** 塗りつぶし色の背景矩形（カラーなしのときは非表示・改修）。 */
    private final Rectangle fillRect = new Rectangle();
    /** 境界線の矩形（カラーなしのときは非表示・改修）。 */
    private final Rectangle borderRect = new Rectangle();
    /** 境界線の幅（表示空間pt）。 */
    private static final double BORDER_WIDTH = 1;
    private TextArea editor;
    /** 編集中の鎖線枠（入力用バウンディングボックス）。 */
    private Rectangle editFrame;
    /** 編集中の拡縮ハンドル（4隅）。 */
    private final Map<ResizeHandle, Rectangle> editHandles = new EnumMap<>(ResizeHandle.class);
    /** 拡縮ドラッグ中のハンドル（null = ドラッグ中でない）。 */
    private ResizeHandle resizingHandle;
    /** 拡縮ドラッグ開始時のユーザー空間 bounds（Undo 用）。 */
    private Rectangle2D resizeOriginalUser;
    /** 編集セッションの ViewModel（確定・拡縮の Undo 登録用）。 */
    private AnnotationViewModel editVm;
    /** エディタを置いている恒等変換の親（シーンルート）。 */
    private Pane editHost;
    /** 選択中に表示するリサイズハンドル（4隅・改修）。 */
    private final Map<ResizeHandle, Rectangle> resizeHandles = new EnumMap<>(ResizeHandle.class);
    /** 選択中か（ハンドルの表示切替用）。 */
    private boolean selected;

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
        content.getChildren().addAll(fillRect, borderRect, text);
        // 改修: 選択中に4隅へリサイズハンドルを表示し、ドラッグで表示領域を拡縮
        for (ResizeHandle position : ResizeHandle.values()) {
            createResizeHandle(position);
        }
        updateView();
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
        content.getChildren().add(handle);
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
        content.setOpacity(memo.getOpacity());

        text.setText(memo.getText().isEmpty() ? "" : memo.getText());
        text.setFont(Font.font(displayFontFamily(memo.getFontFamily()), memo.getFontSize()));
        text.setWrappingWidth(Math.max(8, sideways ? d.getHeight() : d.getWidth()));
        text.setFill(memo.getColor());
        text.setRotate(memo.getRotation());

        double naturalW = text.getLayoutBounds().getWidth();
        double naturalH = text.getLayoutBounds().getHeight();
        double cx = d.getMinX() + d.getWidth() / 2;
        double cy = d.getMinY() + d.getHeight() / 2;
        text.relocate(cx - naturalW / 2, cy - naturalH / 2);

        // リサイズハンドルをバウンディングボックスの4隅へ配置（中心を角に合わせる）
        for (Map.Entry<ResizeHandle, Rectangle> entry : resizeHandles.entrySet()) {
            ResizeHandle position = entry.getKey();
            Rectangle handle = entry.getValue();
            boolean left = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.BOTTOM_LEFT;
            boolean top = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.TOP_RIGHT;
            handle.setX((left ? d.getMinX() : d.getMaxX()) - HANDLE_SIZE / 2);
            handle.setY((top ? d.getMinY() : d.getMaxY()) - HANDLE_SIZE / 2);
        }

        // 編集中はエディタ・鎖線枠・ハンドルも bounds に追従させる（拡縮のライブ反映）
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

        editor = new TextArea(memo.getText());
        editor.getStyleClass().add("memo-editor");
        editor.setWrapText(true);
        editor.setManaged(false);
        // 改修: 枠は鎖線で別途描くため、エディタ本体は透過にする
        editor.setStyle("-fx-text-fill: " + colorWeb(memo.getColor()) + ";");

        // 鎖線の入力用バウンディングボックス（イベントは拾わない）
        editFrame = new Rectangle();
        editFrame.getStyleClass().add("memo-edit-frame");
        editFrame.setMouseTransparent(true);
        content.getChildren().add(editFrame);

        // 4隅に拡縮ハンドル
        for (ResizeHandle position : ResizeHandle.values()) {
            Rectangle handle = createEditHandle(position);
            editHandles.put(position, handle);
            content.getChildren().add(handle);
        }

        // 改修: エディタはズーム等の変換を持つノード階層の外（シーンのルート直下）に置く。
        // 変換付きノード内では Windows IME の変換中文字列（コンポジション窓）の
        // 表示位置がずれて画面の端などに飛ぶため、日本語入力をインラインにするには
        // 恒等変換の階層で描く必要がある。位置・サイズは layoutEditingOverlay で
        // シーン座標に変換して合わせる。
        editHost.getChildren().add(editor);
        // 編集中はモデル本文の Text を隠す（透過エディタとの二重表示を防ぐ）
        text.setVisible(false);
        // 編集中は選択用ハンドルを隠す（編集用ハンドルと重ならないように）
        updateResizeHandlesVisibility();
        // 改修: 日本語IMEの未確定文字列（コンポジション）をインライン表示する。
        // JavaFX の TextArea は入力メソッドイベントを自前処理しないため、標準では
        // Windows のネイティブ変換窓（位置未指定 → 画面左上）に表示されてしまう。
        // InputMethodRequests と onInputMethodTextChanged を設定すると Scene が
        // enableInputMethodEvents(true) を呼び、未確定文字列が InputMethodEvent として
        // このエディタへ届くので、インラインに描き込む。
        editor.setInputMethodRequests(new InlineImeRequests());
        editor.setOnInputMethodTextChanged(new InlineImeHandler());
        layoutEditingOverlay();

        editor.requestFocus();
        editor.selectEnd();

        editor.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && e.isControlDown()) {
                commitEdit(vm);
                e.consume();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                cancelEdit();
                e.consume();
            }
        });
        editor.focusedProperty().addListener((o, ov, nv) -> {
            if (!nv && editor != null) {
                commitEdit(vm);
            }
        });
    }

    /** 編集中のUI（エディタ・鎖線枠・ハンドル）を表示バウンディングボックスへ配置する。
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
            editor.resizeRelocate(cx - w / 2, cy - h / 2, Math.max(60, w), Math.max(18, h));
        }

        // 鎖線枠とハンドルはノード内（表示空間）に配置する
        editFrame.setX(d.getMinX());
        editFrame.setY(d.getMinY());
        editFrame.setWidth(d.getWidth());
        editFrame.setHeight(d.getHeight());
        for (Map.Entry<ResizeHandle, Rectangle> entry : editHandles.entrySet()) {
            ResizeHandle position = entry.getKey();
            Rectangle handle = entry.getValue();
            boolean left = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.BOTTOM_LEFT;
            boolean top = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.TOP_RIGHT;
            handle.setX((left ? d.getMinX() : d.getMaxX()) - HANDLE_SIZE / 2);
            handle.setY((top ? d.getMinY() : d.getMaxY()) - HANDLE_SIZE / 2);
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
            if (resizeOriginalUser != null) {
                Rectangle2D original = resizeOriginalUser;
                resizeOriginalUser = null;
                editVm.commitResize(getModel(), original);
            }
            e.consume();
        });
        return handle;
    }

    /** 拡縮ドラッグ中: 対角（アンカー）を固定してバウンディングボックスをマウスへ追従させる。 */
    private void resizeEditingBox(MouseEvent e) {
        // ノードの座標系は表示空間のため sceneToLocal でそのまま表示座標が得られる
        Point2D mouse = sceneToLocal(e.getSceneX(), e.getSceneY());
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
     * 入力メソッド要求（変換候補窓の表示位置など）。
     * エディタの画面位置を返す（候補窓が入力ボックス付近に表示される）。
     */
    private final class InlineImeRequests implements InputMethodRequests {

        @Override
        public Point2D getTextLocation(int offset) {
            if (editor == null) {
                return new Point2D(0, 0);
            }
            Bounds screen = editor.localToScreen(editor.getBoundsInLocal());
            if (screen == null) {
                return new Point2D(0, 0);
            }
            return new Point2D(screen.getMinX() + 4, screen.getMinY() + 4);
        }

        @Override
        public int getLocationOffset(int x, int y) {
            return 0;
        }

        @Override
        public void cancelLatestCommittedText() {
            // 確定取り消し要求には対応しない
        }

        @Override
        public String getSelectedText() {
            return editor == null ? "" : editor.getSelectedText();
        }
    }

    /** IMEの未確定文字列（コンポジション）をエディタ本文へインライン描き込む。 */
    private final class InlineImeHandler implements EventHandler<InputMethodEvent> {

        /** 本文内の未確定範囲の開始位置（-1 = コンポジションなし）。 */
        private int compStart = -1;
        /** 未確定範囲の長さ。 */
        private int compLength = 0;

        @Override
        public void handle(InputMethodEvent event) {
            if (editor == null) {
                return;
            }
            // 前回の未確定文字列を取り除く
            int at = compStart >= 0 ? compStart : editor.getCaretPosition();
            if (compStart >= 0) {
                editor.deleteText(compStart, compStart + compLength);
                compStart = -1;
                compLength = 0;
            }
            String committed = event.getCommitted();
            if (committed != null && !committed.isEmpty()) {
                editor.insertText(at, committed);
                at += committed.length();
            }
            StringBuilder composed = new StringBuilder();
            for (InputMethodTextRun run : event.getComposed()) {
                composed.append(run.getText());
            }
            if (composed.length() > 0) {
                // 未確定文字列を本文に書き込み、選択表示で示す
                editor.insertText(at, composed.toString());
                compStart = at;
                compLength = composed.length();
                editor.selectRange(compStart, compStart + compLength);
            } else {
                editor.selectRange(at, at);
            }
        }
    }

    private void commitEdit(AnnotationViewModel vm) {
        if (editor == null) {
            return;
        }
        String newText = editor.getText();
        removeEditingOverlay();
        vm.changeMemoText(getModel(), newText);
    }

    private void cancelEdit() {
        if (editor == null) {
            return;
        }
        removeEditingOverlay();
    }

    /** 編集用UI（エディタ・鎖線枠・ハンドル）を取り除く。 */
    private void removeEditingOverlay() {
        TextArea done = editor;
        Rectangle frame = editFrame;
        Pane host = editHost;
        editor = null;
        editFrame = null;
        editHost = null;
        editVm = null;
        resizingHandle = null;
        resizeOriginalUser = null;
        if (done != null && host != null) {
            host.getChildren().remove(done);
        }
        if (frame != null) {
            content.getChildren().remove(frame);
        }
        content.getChildren().removeAll(editHandles.values());
        editHandles.clear();
        // モデル本文の表示を戻し、選択用ハンドルも戻す
        text.setVisible(true);
        updateResizeHandlesVisibility();
    }

    /** 編集中か。 */
    public boolean isEditing() {
        return editor != null;
    }
}
