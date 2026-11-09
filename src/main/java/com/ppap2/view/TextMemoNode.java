package com.ppap2.view;

import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.viewmodel.AnnotationViewModel;

import javafx.geometry.Rectangle2D;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

/**
 * テキストメモ（Subtype=FreeText）。本文をPDF上に常時表示する。
 * ダブルクリックでその場にエディタを開き、確定時に1 Undo（仕様24）。
 */
public final class TextMemoNode extends AnnotationNode {

    private final Text text = new Text();
    private TextArea editor;

    public TextMemoNode(TextMemoAnnotation model, PdfPage page) {
        super(model, page);
        text.getStyleClass().add("memo-text");
        content.getChildren().add(text);
        updateView();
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
        TextMemoAnnotation memo = getModel();
        Rectangle2D d = displayBounds();
        boolean sideways = memo.getRotation() == 90 || memo.getRotation() == 270;

        editor = new TextArea(memo.getText());
        editor.getStyleClass().add("memo-editor");
        editor.setFont(Font.font(displayFontFamily(memo.getFontFamily()), memo.getFontSize()));
        editor.setWrapText(true);
        double w = sideways ? d.getHeight() : d.getWidth();
        double h = sideways ? d.getWidth() : d.getHeight();
        editor.resizeRelocate(d.getMinX() + (sideways ? (d.getWidth() - w) / 2 : 0),
                d.getMinY() + (sideways ? (d.getHeight() - h) / 2 : 0),
                Math.max(60, w), Math.max(18, h));
        editor.setRotate(memo.getRotation());
        content.getChildren().add(editor);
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

    private void commitEdit(AnnotationViewModel vm) {
        if (editor == null) {
            return;
        }
        String newText = editor.getText();
        TextArea done = editor;
        editor = null;
        content.getChildren().remove(done);
        vm.changeMemoText(getModel(), newText);
    }

    private void cancelEdit() {
        if (editor == null) {
            return;
        }
        TextArea done = editor;
        editor = null;
        content.getChildren().remove(done);
    }

    /** 編集中か。 */
    public boolean isEditing() {
        return editor != null;
    }
}
