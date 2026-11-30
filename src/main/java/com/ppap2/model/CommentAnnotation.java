package com.ppap2.model;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** コメント（Subtype=Text）。PDF上ではアイコンのみ表示される。 */
public final class CommentAnnotation extends PdfAnnotationObject {

    public static final double ICON_SIZE = 22;
    /** 新規作成時・色情報が無い場合の既定色（赤字）。 */
    public static final Color DEFAULT_COLOR = Color.rgb(220, 40, 40);

    private String text;
    private String author;
    private LocalDateTime createdAt;
    private CommentStatus status;

    public CommentAnnotation(Rectangle2D iconBounds, String text, String author,
            LocalDateTime createdAt, CommentStatus status, Color color) {
        super(null, iconBounds, color);
        this.text = text == null ? "" : text;
        this.author = author == null ? "" : author;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
        this.status = status == null ? CommentStatus.OPEN : status;
    }

    public CommentAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            String text, String author, LocalDateTime createdAt, CommentStatus status) {
        super(original, bounds, color);
        this.text = text == null ? "" : text;
        this.author = author == null ? "" : author;
        this.createdAt = createdAt;
        this.status = status == null ? CommentStatus.OPEN : status;
    }

    @Override
    public String getSubtype() {
        return "Text";
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text == null ? "" : text;
        markDirty();
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author == null ? "" : author;
        markDirty();
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public CommentStatus getStatus() {
        return status;
    }

    public void setStatus(CommentStatus status) {
        this.status = status;
        markDirty();
    }

    /** 作成日時をPDFのCalendar表現へ変換する。 */
    public Calendar toCalendar() {
        Calendar cal = Calendar.getInstance();
        cal.setTime(java.util.Date.from(createdAt.atZone(ZoneId.systemDefault()).toInstant()));
        return cal;
    }

    /** PDFのCalendar表現から作成日時を復元する。 */
    public static LocalDateTime fromCalendar(Calendar cal) {
        return cal == null ? null
                : LocalDateTime.ofInstant(cal.toInstant(), ZoneId.systemDefault());
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        return new CommentAnnotation(getBounds(), text, author, createdAt, status,
                getColor());
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        CommentAnnotation c = (CommentAnnotation) other;
        return java.util.Objects.equals(text, c.text)
                && java.util.Objects.equals(author, c.author)
                && java.util.Objects.equals(createdAt, c.createdAt)
                && status == c.status;
    }
}
