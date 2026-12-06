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
    private LocalDateTime createdAt;
    private CommentStatus status;
    /** アイコン種別（Acrobat のプロパティ「アイコン」・改修）。 */
    private CommentIcon icon;

    public CommentAnnotation(Rectangle2D iconBounds, String text, String author,
            LocalDateTime createdAt, CommentStatus status, Color color) {
        this(iconBounds, text, author, createdAt, status, color, CommentIcon.COMMENT);
    }

    /** アイコン種別を指定して新規コメントを作る（改修）。 */
    public CommentAnnotation(Rectangle2D iconBounds, String text, String author,
            LocalDateTime createdAt, CommentStatus status, Color color,
            CommentIcon icon) {
        super(null, iconBounds, color);
        this.text = text == null ? "" : text;
        initAuthor(author);
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
        this.status = status == null ? CommentStatus.OPEN : status;
        this.icon = icon == null ? CommentIcon.COMMENT : icon;
    }

    public CommentAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            String text, String author, LocalDateTime createdAt, CommentStatus status) {
        this(original, bounds, color, text, author, createdAt, status,
                CommentIcon.COMMENT);
    }

    /** PDF から読み込んだアイコン種別を保持してコメントを復元する（改修）。 */
    public CommentAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            String text, String author, LocalDateTime createdAt, CommentStatus status,
            CommentIcon icon) {
        super(original, bounds, color);
        this.text = text == null ? "" : text;
        initAuthor(author);
        this.createdAt = createdAt;
        this.status = status == null ? CommentStatus.OPEN : status;
        this.icon = icon == null ? CommentIcon.COMMENT : icon;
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

    /** アイコン種別（Acrobat の「アイコン」・改修）。 */
    public CommentIcon getIcon() {
        return icon;
    }

    public void setIcon(CommentIcon icon) {
        this.icon = icon == null ? CommentIcon.COMMENT : icon;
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
        return new CommentAnnotation(getBounds(), text, getAuthor(), createdAt, status,
                getColor(), icon);
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        CommentAnnotation c = (CommentAnnotation) other;
        return java.util.Objects.equals(text, c.text)
                && java.util.Objects.equals(createdAt, c.createdAt)
                && status == c.status
                && icon == c.icon;
    }
}
