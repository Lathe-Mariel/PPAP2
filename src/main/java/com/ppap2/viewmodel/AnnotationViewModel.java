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

package com.ppap2.viewmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.ppap2.command.AddAnnotationsCommand;
import com.ppap2.command.AddCommentCommand;
import com.ppap2.command.AddHighlightCommand;
import com.ppap2.command.AddImageCommand;
import com.ppap2.command.AddInkCommand;
import com.ppap2.command.AddShapeCommand;
import com.ppap2.command.AddTextMemoCommand;
import com.ppap2.command.CompositeCommand;
import com.ppap2.command.DeleteObjectCommand;
import com.ppap2.command.ReorderObjectCommand;
import com.ppap2.command.DuplicateObjectCommand;
import com.ppap2.command.MoveObjectCommand;
import com.ppap2.command.MoveObjectToPageCommand;
import com.ppap2.command.PropertyChangeCommand;
import com.ppap2.command.UndoManager;
import com.ppap2.command.UndoableCommand;
import com.ppap2.model.AnnotationGroup;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentIcon;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.LineEnding;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.model.ShapeAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;
import com.ppap2.service.PageCoordinateMapper;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * annotation の選択状態と編集操作（View → 本クラス → UndoManager → Command → Model）。
 * ViewModel が Model を直接変更するのはドラッグ中のライブ移動のみで、
 * 確定時に addExecutedMove で履歴へ登録する。
 */
public final class AnnotationViewModel {

    /** annotation が所属するページを解決する（MainViewModel が実装）。 */
    public interface PageLookup {
        PdfPage pageOf(PdfAnnotationObject annotation);
    }

    private final UndoManager undoManager;
    private final PageLookup pageLookup;
    private final Runnable modifiedNotifier;
    /** オブジェクト生成時の作成者名（設定で永続化・改修）。 */
    private Supplier<String> authorSupplier;

    private final ObservableList<PdfAnnotationObject> selection = FXCollections.observableArrayList();
    /** 選択中 annotation が属するページ。 */
    private final ObjectProperty<PdfPage> selectionPage = new SimpleObjectProperty<>();

    /**
     * クリップボードの1項目。コピー時点の複製・コピー元ページ・コピー元グループ。
     * グループIDが null の注釈はグループに属さない。
     */
    private record ClipboardItem(PdfAnnotationObject annotation, PdfPage sourcePage,
            UUID sourceGroupId) {
    }

    /** アプリ内クリップボード（コピー／切り取りした annotation の複製）。 */
    private final List<ClipboardItem> clipboard = new ArrayList<>();
    /** 貼り付けできる内容がクリップボードにあるか（メニューの有効化用）。 */
    private final BooleanProperty clipboardHasContent = new SimpleBooleanProperty(false);

    public AnnotationViewModel(UndoManager undoManager, PageLookup pageLookup,
            Runnable modifiedNotifier) {
        this.undoManager = undoManager;
        this.pageLookup = pageLookup;
        this.modifiedNotifier = modifiedNotifier;
    }

    /** オブジェクト生成時に設定する作成者名の供給元を設定する（改修）。 */
    public void setAuthorSupplier(Supplier<String> authorSupplier) {
        this.authorSupplier = authorSupplier;
    }

    /** 現在の作成者名（設定値）。 */
    private String currentAuthor() {
        String author = authorSupplier == null ? null : authorSupplier.get();
        return author == null ? "" : author.strip();
    }

    /** 作成者名が未設定のオブジェクトへ現在の作成者名を設定する（改修）。 */
    private void applyCurrentAuthor(PdfAnnotationObject annotation) {
        if (annotation == null || !annotation.getAuthor().isBlank()) {
            return;
        }
        String author = currentAuthor();
        if (!author.isEmpty()) {
            annotation.initAuthor(author);
        }
    }

    // -------------------------------------------------------------- selection

    public ObservableList<PdfAnnotationObject> getSelection() {
        return selection;
    }

    /** annotation が属するページ（未所属なら null・プロパティ表示用）。 */
    public PdfPage pageOf(PdfAnnotationObject annotation) {
        return annotation == null ? null : pageLookup.pageOf(annotation);
    }

    public ObjectProperty<PdfPage> selectionPageProperty() {
        return selectionPage;
    }

    /**
     * 選択中オブジェクトが現在属するページに {@link #selectionPage} を合わせ直す（改修）。
     * ページ間移動の Undo/Redo 後に、矢印キー移動の基準ページを正しく保つ。
     */
    public void refreshSelectionPage() {
        if (selection.isEmpty()) {
            selectionPage.set(null);
            return;
        }
        PdfPage page = pageLookup.pageOf(selection.get(0));
        if (page != null) {
            selectionPage.set(page);
        }
    }

    /**
     * 選択を1件にする（null で全解除）。
     * グループ化された annotation は構成メンバー全体を選択する。
     */
    public void select(PdfAnnotationObject annotation, PdfPage page) {
        if (annotation == null) {
            selection.clear();
            selectionPage.set(null);
            return;
        }
        selection.setAll(groupMembers(annotation, page));
        selectionPage.set(page);
    }

    /**
     * Shift+クリック用の選択トグル（改修）。未選択なら選択へ追加し、選択済みなら
     * 選択から外す。グループ化された annotation は構成メンバー全体を単位に扱う。
     * 別ページのオブジェクトが選択されている場合は、そのページの選択を置き換える。
     */
    public void toggleSelection(PdfAnnotationObject annotation, PdfPage page) {
        if (annotation == null) {
            return;
        }
        PdfPage currentPage = selectionPage.get();
        if (!selection.isEmpty() && currentPage != null && currentPage != page) {
            selection.clear();
        }
        List<PdfAnnotationObject> members = groupMembers(annotation, page);
        if (!members.isEmpty() && selection.containsAll(members)) {
            selection.removeAll(members);
            if (selection.isEmpty()) {
                selectionPage.set(null);
            }
        } else {
            for (PdfAnnotationObject member : members) {
                if (!selection.contains(member)) {
                    selection.add(member);
                }
            }
            selectionPage.set(page);
        }
    }

    /** グループ化された annotation なら構成メンバー全体、単体ならその1件を返す。 */
    private static List<PdfAnnotationObject> groupMembers(PdfAnnotationObject annotation,
            PdfPage page) {
        UUID groupId = annotation.getGroupId().orElse(null);
        if (groupId == null || page == null) {
            return List.of(annotation);
        }
        List<PdfAnnotationObject> members = new ArrayList<>();
        for (PdfAnnotationObject a : page.getAnnotations()) {
            if (a.getGroupId().filter(groupId::equals).isPresent()) {
                members.add(a);
            }
        }
        return members.isEmpty() ? List.of(annotation) : members;
    }

    /**
     * 複数の annotation をまとめて選択する（投げ縄選択）。空リストで全解除。
     * 選択対象にグループ化された annotation が含まれる場合は、構成メンバー全体を
     * 選択へ追加する（グループ単位）。
     */
    public void selectMultiple(List<PdfAnnotationObject> items, PdfPage page) {
        if (items.isEmpty()) {
            selection.clear();
            selectionPage.set(null);
            return;
        }
        Set<UUID> groupIds = new LinkedHashSet<>();
        for (PdfAnnotationObject a : items) {
            a.getGroupId().ifPresent(groupIds::add);
        }
        List<PdfAnnotationObject> result = new ArrayList<>(items);
        if (!groupIds.isEmpty() && page != null) {
            for (PdfAnnotationObject a : page.getAnnotations()) {
                if (a.getGroupId().filter(groupIds::contains).isPresent()
                        && !result.contains(a)) {
                    result.add(a);
                }
            }
        }
        selection.setAll(result);
        selectionPage.set(page);
    }

    public boolean isSelected(PdfAnnotationObject annotation) {
        return selection.contains(annotation);
    }

    /**
     * 選択中のテキストメモを選択解除する（改修: 他のツール使用時）。
     * テキストメモ以外が同時に選択されている場合は、それらの選択は維持する。
     */
    public void deselectTextMemos() {
        boolean hasTextMemo = false;
        for (PdfAnnotationObject annotation : selection) {
            if (annotation instanceof TextMemoAnnotation) {
                hasTextMemo = true;
                break;
            }
        }
        if (!hasTextMemo) {
            return;
        }
        List<PdfAnnotationObject> remaining = new ArrayList<>();
        for (PdfAnnotationObject annotation : selection) {
            if (!(annotation instanceof TextMemoAnnotation)) {
                remaining.add(annotation);
            }
        }
        if (remaining.isEmpty()) {
            select(null, null);
        } else {
            selectMultiple(remaining, selectionPage.get());
        }
    }

    // ------------------------------------------------------------------- add

    public void addComment(PdfPage page, CommentAnnotation annotation) {
        applyCurrentAuthor(annotation);
        execute(new AddCommentCommand(page, annotation));
        select(annotation, page);
    }

    public void addTextMemo(PdfPage page, TextMemoAnnotation annotation) {
        applyCurrentAuthor(annotation);
        execute(new AddTextMemoCommand(page, annotation));
        select(annotation, page);
    }

    /**
     * テキストツールで新規作成したメモを、編集確定まで Undo 履歴に登録せずに
     * ページへ仮配置する（改修）。
     *
     * <p>何も入力せず ESC で取り消された場合に、空のテキストボックスや
     * 「テキストメモ追加」の Undo 履歴を残さないための準備。
     * {@link #commitNewTextMemo} または {@link #cancelNewTextMemo} で終了する。</p>
     */
    public void beginTextMemo(PdfPage page, TextMemoAnnotation annotation) {
        applyCurrentAuthor(annotation);
        page.getAnnotations().add(annotation);
        select(annotation, page);
    }

    /** 仮配置中の新規テキストメモを確定し、「追加」1 Undo として履歴へ登録する（改修）。 */
    public void commitNewTextMemo(PdfPage page, TextMemoAnnotation annotation) {
        undoManager.addExecuted(new AddTextMemoCommand(page, annotation));
        notifyModified();
    }

    /** 仮配置中の新規テキストメモを破棄する（履歴に残さない・改修）。 */
    public void cancelNewTextMemo(PdfPage page, TextMemoAnnotation annotation) {
        // 編集中に保存されていた場合は、保存済みPDFからも消す必要があるため未保存マークを立てる
        boolean alreadySaved = annotation.getOriginal().isPresent();
        page.getAnnotations().remove(annotation);
        selection.remove(annotation);
        if (alreadySaved) {
            notifyModified();
        }
    }

    public void addHighlight(PdfPage page, HighlightAnnotation annotation) {
        applyCurrentAuthor(annotation);
        execute(new AddHighlightCommand(page, annotation));
    }

    public void addInk(PdfPage page, InkAnnotation annotation) {
        applyCurrentAuthor(annotation);
        execute(new AddInkCommand(page, annotation));
    }

    public void addShape(PdfPage page, ShapeAnnotation annotation) {
        applyCurrentAuthor(annotation);
        execute(new AddShapeCommand(page, annotation));
        select(annotation, page);
    }

    public void addImage(PdfPage page, ImageAnnotation annotation) {
        applyCurrentAuthor(annotation);
        execute(new AddImageCommand(page, annotation));
        select(annotation, page);
    }

    /** トルツメの取消線の色（校正赤字）。 */
    private static final Color TORITSUME_COLOR = Color.rgb(220, 40, 40);
    private static final float TORITSUME_STROKE_WIDTH = 1.5f;

    /**
     * Text Select の選択行に取消線を引く（トルツメ・仕様19。1回 = 1 Undo）。
     *
     * <p>複数行は1グループとして束ね、グループ単位で選択・移動・削除できる。</p>
     *
     * @return 追加した取消線（選択が空なら空リスト）
     */
    public List<PdfAnnotationObject> addToritsume(PdfPage page, PdfSelection selection) {
        if (page == null || selection == null || selection.isEmpty()) {
            return List.of();
        }
        AnnotationGroup group = new AnnotationGroup();
        List<PdfAnnotationObject> members = new ArrayList<>();
        for (Rectangle2D line : selection.getLineRects()) {
            double y = (line.getMinY() + line.getMaxY()) / 2;
            LineAnnotation strike = new LineAnnotation(
                    PageCoordinateMapper.toUser(line.getMinX(), y, page),
                    PageCoordinateMapper.toUser(line.getMaxX(), y, page),
                    TORITSUME_COLOR, TORITSUME_STROKE_WIDTH,
                    LineEnding.NONE, LineEnding.NONE);
            applyCurrentAuthor(strike);
            group.add(strike);
            members.add(strike);
        }
        if (members.isEmpty()) {
            return List.of();
        }
        execute(new AddAnnotationsCommand(page, members, "トルツメ"));
        return members;
    }

    // --------------------------------------------------------------- grouping

    /**
     * 選択したオブジェクトを1つのグループにまとめる（改修）。
     *
     * <p>グループIDはセッション内だけで保持し、保存PDFには含まれないため
     * 未保存マークは立てない。Undo/Redo の対象にはする。</p>
     */
    public void groupSelection(List<PdfAnnotationObject> targets) {
        List<PdfAnnotationObject> members = groupableMembers(targets);
        if (members.size() < 2) {
            return;
        }
        Map<PdfAnnotationObject, UUID> oldIds = new LinkedHashMap<>();
        for (PdfAnnotationObject member : members) {
            oldIds.put(member, member.getGroupId().orElse(null));
        }
        UUID groupId = UUID.randomUUID();
        undoManager.execute(new PropertyChangeCommand("グループ化",
                () -> members.forEach(member -> member.setGroupId(groupId)),
                () -> members.forEach(member -> member.setGroupId(oldIds.get(member)))));
    }

    /**
     * 選択したオブジェクトのグループ化を解除する（改修）。
     * 選択にグループの一部が含まれる場合は、構成メンバー全体を解除する。
     */
    public void ungroupSelection(List<PdfAnnotationObject> targets) {
        List<PdfAnnotationObject> grouped = new ArrayList<>();
        Map<PdfAnnotationObject, UUID> oldIds = new LinkedHashMap<>();
        for (PdfAnnotationObject member : expandGroups(targets)) {
            member.getGroupId().ifPresent(id -> {
                grouped.add(member);
                oldIds.put(member, id);
            });
        }
        if (grouped.isEmpty()) {
            return;
        }
        undoManager.execute(new PropertyChangeCommand("グループ化を解除",
                () -> grouped.forEach(member -> member.setGroupId(null)),
                () -> grouped.forEach(member -> member.setGroupId(oldIds.get(member)))));
    }

    /** 同一ページ上でグループ化できるメンバー（既存グループは構成メンバー全体に展開）。 */
    private List<PdfAnnotationObject> groupableMembers(List<PdfAnnotationObject> targets) {
        List<PdfAnnotationObject> expanded = expandGroups(targets);
        PdfPage page = null;
        for (PdfAnnotationObject annotation : expanded) {
            page = pageLookup.pageOf(annotation);
            if (page != null) {
                break;
            }
        }
        if (page == null) {
            return List.of();
        }
        Set<PdfAnnotationObject> unique = Collections.newSetFromMap(new LinkedHashMap<>());
        for (PdfAnnotationObject annotation : expanded) {
            if (!(annotation instanceof UnsupportedAnnotation)
                    && pageLookup.pageOf(annotation) == page) {
                unique.add(annotation);
            }
        }
        return new ArrayList<>(unique);
    }

    /** 選択に含まれるグループの構成メンバー全体を返す（改修）。 */
    private List<PdfAnnotationObject> expandGroups(List<PdfAnnotationObject> targets) {
        Set<PdfAnnotationObject> result = Collections.newSetFromMap(new LinkedHashMap<>());
        if (targets == null) {
            return new ArrayList<>();
        }
        for (PdfAnnotationObject target : targets) {
            if (target == null) {
                continue;
            }
            result.add(target);
            UUID groupId = target.getGroupId().orElse(null);
            PdfPage page = pageLookup.pageOf(target);
            if (groupId != null && page != null) {
                for (PdfAnnotationObject annotation : page.getAnnotations()) {
                    if (annotation.getGroupId().filter(groupId::equals).isPresent()) {
                        result.add(annotation);
                    }
                }
            }
        }
        return new ArrayList<>(result);
    }

    // ------------------------------------------------------------------ move

    /** ドラッグ中のライブ移動（Model を直接変更、履歴未登録）。 */
    public void translateDirect(List<PdfAnnotationObject> targets, double dx, double dy) {
        for (PdfAnnotationObject target : targets) {
            target.translate(dx, dy);
        }
    }

    /** ドラッグ確定時に呼ぶ（実行済みの移動を1 Undo として登録）。 */
    public void commitMove(List<PdfAnnotationObject> targets, double dx, double dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        undoManager.addExecuted(new MoveObjectCommand(targets, dx, dy));
        notifyModified();
    }

    /**
     * ドラッグ確定時に、別ページへ移動した結果を1 Undo として登録する（改修）。
     *
     * <p>呼び出し側で移動先ページの座標系へライブ移動済みであること。
     * ページ所属の付け替えだけを行い、移動量 {@code dx}/{@code dy} は
     * 移動元ページ上の元位置から最終位置までの通算値として履歴に残す。</p>
     */
    public void commitMoveToPage(List<PdfAnnotationObject> targets, PdfPage targetPage,
            double dx, double dy) {
        if (targets == null || targets.isEmpty() || targetPage == null) {
            return;
        }
        Map<PdfAnnotationObject, PdfPage> sourcePages = new LinkedHashMap<>();
        Map<PdfAnnotationObject, Integer> sourceIndexes = new LinkedHashMap<>();
        for (PdfAnnotationObject target : targets) {
            PdfPage source = pageLookup.pageOf(target);
            if (source != null) {
                sourcePages.put(target, source);
                sourceIndexes.put(target, source.getAnnotations().indexOf(target));
            }
        }
        if (sourcePages.isEmpty()) {
            return;
        }
        MoveObjectToPageCommand command = new MoveObjectToPageCommand(
                targets, sourcePages, sourceIndexes, targetPage, dx, dy);
        command.applyPageChange();
        // 選択は移動先ページの上に移ったので、矢印キー移動などの基準ページを更新する
        selectionPage.set(targetPage);
        undoManager.addExecuted(command);
        notifyModified();
    }

    /** 矢印キー等による移動（1回 = 1 Undo）。 */
    public void move(List<PdfAnnotationObject> targets, double dx, double dy) {
        if (targets.isEmpty() || (dx == 0 && dy == 0)) {
            return;
        }
        execute(new MoveObjectCommand(targets, dx, dy));
    }

    // ---------------------------------------------------------------- delete

    /**
     * 選択中（または指定）の annotation を削除する。
     * グループ化された annotation は構成メンバー全体をまとめて削除する。
     */
    public void delete(List<PdfAnnotationObject> targets) {
        List<PdfAnnotationObject> expanded = expandedTargets(targets);
        if (expanded.isEmpty()) {
            return;
        }
        // ページ単位にまとめて削除する（ページ跨ぎは CompositeCommand = 1 undo）
        Map<PdfPage, List<PdfAnnotationObject>> byPage = new LinkedHashMap<>();
        for (PdfAnnotationObject target : expanded) {
            byPage.computeIfAbsent(pageLookup.pageOf(target), k -> new ArrayList<>())
                    .add(target);
        }
        List<UndoableCommand> commands = new ArrayList<>();
        for (Map.Entry<PdfPage, List<PdfAnnotationObject>> e : byPage.entrySet()) {
            commands.add(new DeleteObjectCommand(e.getKey(), e.getValue()));
        }
        selection.removeAll(expanded);
        execute(commands.size() == 1
                ? commands.get(0)
                : new CompositeCommand("削除", commands));
    }

    /**
     * 削除・コピーの対象をグループ単位に展開する（グループ選択用）。
     * ページに属さない annotation は対象外。
     */
    private List<PdfAnnotationObject> expandedTargets(List<PdfAnnotationObject> targets) {
        Set<PdfAnnotationObject> expanded = new LinkedHashSet<>();
        for (PdfAnnotationObject target : targets) {
            PdfPage page = pageLookup.pageOf(target);
            if (page == null) {
                continue;
            }
            expanded.add(target);
            UUID groupId = target.getGroupId().orElse(null);
            if (groupId != null) {
                for (PdfAnnotationObject a : page.getAnnotations()) {
                    if (a.getGroupId().filter(groupId::equals).isPresent()) {
                        expanded.add(a);
                    }
                }
            }
        }
        return new ArrayList<>(expanded);
    }

    // -------------------------------------------------------------- clipboard

    /** 貼り付けできる内容がクリップボードにあるか（メニューの有効化用）。 */
    public BooleanProperty clipboardHasContentProperty() {
        return clipboardHasContent;
    }

    /** 選択中の annotation をクリップボードへコピーする（グループは構成メンバー全体）。 */
    public void copySelectionToClipboard() {
        storeSelectionInClipboard(false);
    }

    /** 選択中の annotation をクリップボードへコピーして削除する（切り取り・1 Undo）。 */
    public void cutSelectionToClipboard() {
        storeSelectionInClipboard(true);
    }

    private void storeSelectionInClipboard(boolean cut) {
        if (selection.isEmpty()) {
            return;
        }
        List<PdfAnnotationObject> targets = expandedTargets(selection);
        List<ClipboardItem> items = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            PdfPage page = pageLookup.pageOf(target);
            PdfAnnotationObject copy = target.copy();
            if (page == null || copy == null) {
                continue;
            }
            items.add(new ClipboardItem(copy, page, target.getGroupId().orElse(null)));
        }
        if (items.isEmpty()) {
            return;
        }
        clipboard.clear();
        clipboard.addAll(items);
        clipboardHasContent.set(true);
        if (cut) {
            delete(targets);
        }
    }

    /**
     * クリップボードの annotation を指定ページへ貼り付ける（1 Undo）。
     *
     * <p>コピー元と異なるページへ貼り付ける場合は、表示空間（ページ左上原点・
     * 回転適用済み）の位置を保つ。同一ページへの貼り付けは元と重ならないよう
     * 少し右下へずらす。コピー元のグループは新しいグループIDで再現する。</p>
     */
    public void pasteFromClipboard(PdfPage targetPage) {
        if (targetPage == null || clipboard.isEmpty()) {
            return;
        }
        List<PdfAnnotationObject> pasted = new ArrayList<>();
        Map<UUID, UUID> remappedGroups = new LinkedHashMap<>();
        for (ClipboardItem item : clipboard) {
            PdfAnnotationObject copy = item.annotation().copy();
            if (copy == null) {
                continue;
            }
            placeOnPage(copy, item.sourcePage(), targetPage);
            UUID sourceGroup = item.sourceGroupId();
            if (sourceGroup != null) {
                copy.setGroupId(remappedGroups.computeIfAbsent(
                        sourceGroup, key -> UUID.randomUUID()));
            }
            // 複製と同様に、貼り付けたオブジェクトの作成者は現在の作成者名にする
            String author = currentAuthor();
            if (!author.isEmpty()) {
                copy.initAuthor(author);
            }
            pasted.add(copy);
        }
        if (pasted.isEmpty()) {
            return;
        }
        execute(new AddAnnotationsCommand(targetPage, pasted, "貼り付け"));
        selectMultiple(pasted, targetPage);
    }

    /**
     * コピー元ページでの表示位置を基準に、貼り付け先ページのユーザー座標へ移す。
     * 同一ページなら重ならないよう右下へずらす。
     */
    private static void placeOnPage(PdfAnnotationObject annotation,
            PdfPage sourcePage, PdfPage targetPage) {
        Rectangle2D display = PageCoordinateMapper.rectToDisplay(
                annotation.getBounds(), sourcePage);
        if (sourcePage == targetPage) {
            display = new Rectangle2D(
                    display.getMinX() + DUPLICATE_OFFSET,
                    display.getMinY() + DUPLICATE_OFFSET,
                    display.getWidth(), display.getHeight());
        }
        Rectangle2D target = PageCoordinateMapper.rectToUser(display, targetPage);
        annotation.translate(target.getMinX() - annotation.getBounds().getMinX(),
                target.getMinY() - annotation.getBounds().getMinY());
    }

    // -------------------------------------------------------------- duplicate

    /** 複製時のオフセット（表示空間pt。右下へずらす）。 */
    private static final double DUPLICATE_OFFSET = 12;

    /**
     * annotation を複製し、元より少し右下へ配置する（コンテキストメニュー「複製」・改修）。
     * 1回の複製 = 1 Undo。複製後の annotation を選択する。
     */
    public void duplicate(PdfAnnotationObject target) {
        if (target == null) {
            return;
        }
        PdfPage page = pageLookup.pageOf(target);
        PdfAnnotationObject copy = target.copy();
        if (page == null || copy == null) {
            return;
        }
        // 複製も生成物として現在の作成者名を設定する（改修）
        String duplicateAuthor = currentAuthor();
        if (!duplicateAuthor.isEmpty()) {
            copy.initAuthor(duplicateAuthor);
        }
        // 表示空間で右下へのオフセットをユーザー空間へ変換（ページ回転を考慮）
        Point2D origin = PageCoordinateMapper.toUser(0, 0, page);
        Point2D offset = PageCoordinateMapper.toUser(
                DUPLICATE_OFFSET, DUPLICATE_OFFSET, page);
        copy.translate(offset.getX() - origin.getX(), offset.getY() - origin.getY());
        execute(new DuplicateObjectCommand(page, copy));
        select(copy, page);
    }

    // ----------------------------------------------------------- property ops

    /** コメント本文編集（編集確定 = 1 Undo）。 */
    public void changeCommentText(CommentAnnotation comment, String newText) {
        String old = comment.getText();
        if (Objects.equals(old, newText)) {
            return;
        }
        execute(new PropertyChangeCommand("コメント編集",
                () -> comment.setText(newText),
                () -> comment.setText(old)));
    }

    /** コメントのアイコン種別変更（プロパティ「アイコン」・改修。1回 = 1 Undo）。 */
    public void changeCommentIcon(CommentAnnotation comment, CommentIcon icon) {
        if (comment == null || icon == null) {
            return;
        }
        CommentIcon old = comment.getIcon();
        if (old == icon) {
            return;
        }
        execute(new PropertyChangeCommand("コメントアイコン変更",
                () -> comment.setIcon(icon),
                () -> comment.setIcon(old)));
    }

    public void changeCommentStatus(CommentAnnotation comment, CommentStatus status) {
        CommentStatus old = comment.getStatus();
        if (old == status) {
            return;
        }
        execute(new PropertyChangeCommand("コメント状態変更",
                () -> comment.setStatus(status),
                () -> comment.setStatus(old)));
    }

    public void changeMemoText(TextMemoAnnotation memo, String newText) {
        changeMemoText(memo, newText, null);
    }

    /**
     * テキストメモの本文と枠（自動調整後の bounds）を 1 Undo で更新する（改修）。
     *
     * @param newBounds 新しい枠。null なら枠は変更しない。
     */
    public void changeMemoText(TextMemoAnnotation memo, String newText,
            Rectangle2D newBounds) {
        String old = memo.getText();
        Rectangle2D oldBounds = memo.getBounds();
        Rectangle2D target = newBounds == null ? oldBounds : newBounds;
        boolean textSame = Objects.equals(old, newText);
        boolean boundsSame = oldBounds.equals(target);
        if (textSame && boundsSame) {
            return;
        }
        execute(new PropertyChangeCommand("テキストメモ編集",
                () -> {
                    memo.setText(newText);
                    memo.setBounds(target);
                },
                () -> {
                    memo.setText(old);
                    memo.setBounds(oldBounds);
                }));
    }

    public void changeMemoColor(TextMemoAnnotation memo, Color newColor) {
        Color old = memo.getColor();
        if (old.equals(newColor)) {
            return;
        }
        execute(new PropertyChangeCommand("色変更",
                () -> memo.setColor(newColor),
                () -> memo.setColor(old)));
    }

    public void changeMemoFontFamily(TextMemoAnnotation memo, String family) {
        String old = memo.getFontFamily();
        if (Objects.equals(old, family)) {
            return;
        }
        execute(new PropertyChangeCommand("フォント変更",
                () -> memo.setFontFamily(family),
                () -> memo.setFontFamily(old)));
    }

    public void changeMemoFontSize(TextMemoAnnotation memo, float newSize) {
        float old = memo.getFontSize();
        if (old == newSize) {
            return;
        }
        execute(new PropertyChangeCommand("フォントサイズ変更",
                () -> memo.setFontSize(newSize),
                () -> memo.setFontSize(old)));
    }

    /** テキストメモの不透明度変更（改修）。 */
    public void changeMemoOpacity(TextMemoAnnotation memo, double newOpacity) {
        double old = memo.getOpacity();
        if (old == newOpacity) {
            return;
        }
        execute(new PropertyChangeCommand("不透明度変更",
                () -> memo.setOpacity(newOpacity),
                () -> memo.setOpacity(old)));
    }

    /** テキストメモの塗りつぶし色変更（null = カラーなし・改修）。 */
    public void changeMemoFillColor(TextMemoAnnotation memo, Color newColor) {
        Color old = memo.getFillColor();
        if (Objects.equals(old, newColor)) {
            return;
        }
        execute(new PropertyChangeCommand("塗りつぶし色変更",
                () -> memo.setFillColor(newColor),
                () -> memo.setFillColor(old)));
    }

    /** テキストメモの境界線色変更（null = カラーなし・改修）。 */
    public void changeMemoBorderColor(TextMemoAnnotation memo, Color newColor) {
        Color old = memo.getBorderColor();
        if (Objects.equals(old, newColor)) {
            return;
        }
        execute(new PropertyChangeCommand("境界線色変更",
                () -> memo.setBorderColor(newColor),
                () -> memo.setBorderColor(old)));
    }

    /** テキストメモの境界線スタイル変更（改修。1回 = 1 Undo）。 */
    public void changeMemoBorderStyle(TextMemoAnnotation memo,
            TextMemoAnnotation.BorderStyle newStyle) {
        TextMemoAnnotation.BorderStyle old = memo.getBorderStyle();
        if (old == newStyle) {
            return;
        }
        execute(new PropertyChangeCommand("境界線スタイル変更",
                () -> memo.setBorderStyle(newStyle),
                () -> memo.setBorderStyle(old)));
    }

    public void changeHighlightColor(HighlightAnnotation highlight, Color newColor) {
        Color old = highlight.getColor();
        if (old.equals(newColor)) {
            return;
        }
        execute(new PropertyChangeCommand("ハイライト色変更",
                () -> highlight.setColor(newColor),
                () -> highlight.setColor(old)));
    }

    /** 色変更（コメント・メモ以外の共通）。 */
    public void changeColor(PdfAnnotationObject annotation, Color newColor) {
        if (annotation instanceof TextMemoAnnotation memo) {
            changeMemoColor(memo, newColor);
            return;
        }
        if (annotation instanceof HighlightAnnotation highlight) {
            changeHighlightColor(highlight, newColor);
            return;
        }
        Color old = annotation.getColor();
        if (old.equals(newColor)) {
            return;
        }
        execute(new PropertyChangeCommand("色変更",
                () -> annotation.setColor(newColor),
                () -> annotation.setColor(old)));
    }

    /** 線幅変更（Ink/Line/Square/Circle）。 */
    public void changeStrokeWidth(PdfAnnotationObject annotation, float newWidth) {
        float old = strokeWidthOf(annotation);
        if (old == newWidth) {
            return;
        }
        execute(new PropertyChangeCommand("線幅変更",
                () -> applyStrokeWidth(annotation, newWidth),
                () -> applyStrokeWidth(annotation, old)));
    }

    /** 円の塗りつぶし色変更（null = カラーなし・改修）。 */
    public void changeCircleFillColor(CircleAnnotation circle, Color newColor) {
        Color old = circle.getFillColor();
        if (Objects.equals(old, newColor)) {
            return;
        }
        execute(new PropertyChangeCommand("塗りつぶし色変更",
                () -> circle.setFillColor(newColor),
                () -> circle.setFillColor(old)));
    }

    /** テキストメモを90度回転。 */
    public void rotateMemo(TextMemoAnnotation memo) {
        execute(new PropertyChangeCommand("回転",
                memo::rotateBy90,
                memo::rotateByMinus90));
    }

    /** 線注釈を回転。 */
    public void rotateLine(LineAnnotation line) {
        execute(new PropertyChangeCommand("回転",
                () -> line.rotate(15),
                () -> line.rotate(-15)));
    }

    /** 線注釈の始点・終点エンディング変更（1 Undo）。 */
    public void changeLineEndings(LineAnnotation line, LineEnding newStart,
            LineEnding newEnd) {
        LineEnding oldStart = line.getStartEnding();
        LineEnding oldEnd = line.getEndEnding();
        if (oldStart == newStart && oldEnd == newEnd) {
            return;
        }
        execute(new PropertyChangeCommand("矢印スタイル変更",
                () -> line.setEndings(newStart, newEnd),
                () -> line.setEndings(oldStart, oldEnd)));
    }

    /** 手書きの不透明度変更（仕様11）。 */
    public void changeInkOpacity(InkAnnotation ink, double newOpacity) {
        double old = ink.getOpacity();
        if (old == newOpacity) {
            return;
        }
        execute(new PropertyChangeCommand("不透明度変更",
                () -> ink.setOpacity(newOpacity),
                () -> ink.setOpacity(old)));
    }

    /** 画像の拡大縮小（中心保存、仕様22）。 */
    public void scaleImage(ImageAnnotation image, double factor) {
        execute(new PropertyChangeCommand("拡大縮小",
                () -> image.scale(factor),
                () -> image.scale(1 / factor)));
    }

    /** ハンドルドラッグ中のライブリサイズ（Model を直接変更、履歴未登録。改修）。 */
    public void resizeDirect(PdfAnnotationObject annotation, Rectangle2D userBounds) {
        annotation.setBounds(userBounds);
    }

    /** ハンドルドラッグ確定時に呼ぶ（実行済みのリサイズを1 Undo として登録。改修）。 */
    public void commitResize(PdfAnnotationObject annotation, Rectangle2D oldUserBounds) {
        if (annotation.getBounds().equals(oldUserBounds)) {
            return;
        }
        Rectangle2D newBounds = annotation.getBounds();
        undoManager.addExecuted(new PropertyChangeCommand("リサイズ",
                () -> annotation.setBounds(newBounds),
                () -> annotation.setBounds(oldUserBounds)));
        notifyModified();
    }

    /** 手書きのハンドルドラッグ中（ストロークを直接拡縮、履歴未登録・改修）。 */
    public void resizeInkDirect(InkAnnotation ink, Rectangle2D userBounds) {
        ink.scaleTo(userBounds);
    }

    /**
     * 手書きの拡縮確定（1 Undo・改修）。ストロークの点列と外接矩形をまとめて
     * 元に戻せるよう、ドラッグ前のストローク複製を履歴へ登録する。
     */
    public void commitInkResize(InkAnnotation ink, List<InkStroke> oldStrokes,
            Rectangle2D oldBounds) {
        if (ink.getBounds().equals(oldBounds)) {
            return;
        }
        List<InkStroke> newStrokes = ink.copyStrokes();
        undoManager.addExecuted(new PropertyChangeCommand("リサイズ",
                () -> ink.replaceStrokes(newStrokes),
                () -> ink.replaceStrokes(oldStrokes)));
        notifyModified();
    }

    /** 直線の端点ドラッグ中のライブ変更（Model を直接変更、履歴未登録。改修）。 */
    public void resizeLineDirect(LineAnnotation line, boolean moveStart, Point2D userPoint) {
        if (moveStart) {
            line.setEndpoints(userPoint, line.getEnd());
        } else {
            line.setEndpoints(line.getStart(), userPoint);
        }
    }

    /** 直線の端点ドラッグ確定時に呼ぶ（実行済みのリサイズを1 Undo として登録。改修）。 */
    public void commitLineResize(LineAnnotation line, Point2D oldStart, Point2D oldEnd) {
        if (line.getStart().equals(oldStart) && line.getEnd().equals(oldEnd)) {
            return;
        }
        Point2D newStart = line.getStart();
        Point2D newEnd = line.getEnd();
        undoManager.addExecuted(new PropertyChangeCommand("リサイズ",
                () -> line.setEndpoints(newStart, newEnd),
                () -> line.setEndpoints(oldStart, oldEnd)));
        notifyModified();
    }

    /** ハイライトの行矩形ドラッグ中のライブ変更（履歴未登録。改修）。 */
    public void resizeHighlightDirect(HighlightAnnotation highlight,
            List<Rectangle2D> userQuads) {
        highlight.setQuads(userQuads);
    }

    /** ハイライトの行矩形ドラッグ確定時に呼ぶ（1 Undo として登録。改修）。 */
    public void commitHighlightResize(HighlightAnnotation highlight,
            List<Rectangle2D> oldUserQuads) {
        List<Rectangle2D> newQuads = highlight.copyQuads();
        if (newQuads.equals(oldUserQuads)) {
            return;
        }
        undoManager.addExecuted(new PropertyChangeCommand("リサイズ",
                () -> highlight.setQuads(newQuads),
                () -> highlight.setQuads(oldUserQuads)));
        notifyModified();
    }

    /** ポップアップノートを変更する（ハイライト・図形のコンテキストメニュー・改修）。 */
    public void changePopupNote(PdfAnnotationObject target, String note) {
        if (target == null) {
            return;
        }
        String oldText = target.getPopupNote();
        String newText = note == null ? "" : note;
        if (oldText.equals(newText)) {
            return;
        }
        execute(new PropertyChangeCommand("ポップアップノート",
                () -> target.setPopupNote(newText),
                () -> target.setPopupNote(oldText)));
    }

    /** 注釈を最前面へ移動する（画像のコンテキストメニュー・改修）。 */
    public void bringToFront(PdfAnnotationObject target) {
        reorderToEdge(target, true);
    }

    /** 注釈を最背面へ移動する（画像のコンテキストメニュー・改修）。 */
    public void sendToBack(PdfAnnotationObject target) {
        reorderToEdge(target, false);
    }

    private void reorderToEdge(PdfAnnotationObject target, boolean front) {
        if (target == null) {
            return;
        }
        PdfPage page = pageLookup.pageOf(target);
        if (page == null) {
            return;
        }
        int index = page.getAnnotations().indexOf(target);
        if (index < 0) {
            return;
        }
        // 既に端にある場合は何もしない（不要な Undo を積まない）
        if (front ? index == page.getAnnotations().size() - 1 : index == 0) {
            return;
        }
        execute(new ReorderObjectCommand(page, target, front));
    }

    /** 画像を90度回転（仕様22。縦横も入れ替え、中心は保存する）。 */
    public void rotateImage(ImageAnnotation image) {
        double old = image.getRotation();
        execute(new PropertyChangeCommand("回転",
                () -> {
                    image.setRotation((old + 90) % 360);
                    image.swapBounds();
                },
                () -> {
                    image.setRotation(old);
                    image.swapBounds();
                }));
    }

    // ------------------------------------------------- multi-target operations

    /**
     * 複数対象への属性変更を1 Undo にまとめる（コンテキストメニューの複数選択用）。
     * getter で変更前の値を取得し、setter で適用・復元する。
     */
    private <S> void changeAll(String description, List<PdfAnnotationObject> targets,
            java.util.function.Function<PdfAnnotationObject, S> getter,
            java.util.function.BiConsumer<PdfAnnotationObject, S> setter, S newValue) {
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            S old = getter.apply(target);
            if (Objects.equals(old, newValue)) {
                continue;
            }
            commands.add(new PropertyChangeCommand(description,
                    () -> setter.accept(target, newValue),
                    () -> setter.accept(target, old)));
        }
        executeAll(commands, description);
    }

    /** 複数コマンドを1 Undo にまとめて実行する（空なら何もしない）。 */
    private void executeAll(List<UndoableCommand> commands, String description) {
        if (commands.isEmpty()) {
            return;
        }
        UndoableCommand command = commands.size() == 1
                ? commands.get(0) : new CompositeCommand(description, commands);
        undoManager.execute(command);
        notifyModified();
    }

    /** 複数対象の色変更（1 Undo）。 */
    public void changeColorAll(List<PdfAnnotationObject> targets, Color newColor) {
        changeAll("色変更", targets, PdfAnnotationObject::getColor,
                PdfAnnotationObject::setColor, newColor);
    }

    /** 複数テキストメモのフォント変更（1 Undo）。 */
    public void changeMemoFontFamilyAll(List<PdfAnnotationObject> targets, String family) {
        changeAll("フォント変更", targets,
                a -> ((TextMemoAnnotation) a).getFontFamily(),
                (a, v) -> ((TextMemoAnnotation) a).setFontFamily(v), family);
    }

    /** 複数テキストメモのフォントサイズ変更（1 Undo）。 */
    public void changeMemoFontSizeAll(List<PdfAnnotationObject> targets, float size) {
        changeAll("フォントサイズ変更", targets,
                a -> ((TextMemoAnnotation) a).getFontSize(),
                (a, v) -> ((TextMemoAnnotation) a).setFontSize(v), size);
    }

    /** 複数テキストメモの塗りつぶし色変更（1 Undo・null = カラーなし）。 */
    public void changeMemoFillColorAll(List<PdfAnnotationObject> targets, Color color) {
        changeAll("塗りつぶし色変更", targets,
                a -> ((TextMemoAnnotation) a).getFillColor(),
                (a, v) -> ((TextMemoAnnotation) a).setFillColor(v), color);
    }

    /** 複数テキストメモの境界線色変更（1 Undo・null = カラーなし）。 */
    public void changeMemoBorderColorAll(List<PdfAnnotationObject> targets, Color color) {
        changeAll("境界線色変更", targets,
                a -> ((TextMemoAnnotation) a).getBorderColor(),
                (a, v) -> ((TextMemoAnnotation) a).setBorderColor(v), color);
    }

    /** 複数テキストメモの境界線スタイル変更（1 Undo）。 */
    public void changeMemoBorderStyleAll(List<PdfAnnotationObject> targets,
            TextMemoAnnotation.BorderStyle style) {
        changeAll("境界線スタイル変更", targets,
                a -> ((TextMemoAnnotation) a).getBorderStyle(),
                (a, v) -> ((TextMemoAnnotation) a).setBorderStyle(v), style);
    }

    /** 複数図形・手書きの線幅変更（1 Undo）。 */
    public void changeStrokeWidthAll(List<PdfAnnotationObject> targets, float width) {
        changeAll("線幅変更", targets, AnnotationViewModel::strokeWidthOf,
                AnnotationViewModel::applyStrokeWidth, width);
    }

    /** 複数円の塗りつぶし色変更（1 Undo・null = カラーなし・改修）。 */
    public void changeCircleFillColorAll(List<PdfAnnotationObject> targets, Color color) {
        changeAll("塗りつぶし色変更", targets,
                a -> ((CircleAnnotation) a).getFillColor(),
                (a, v) -> ((CircleAnnotation) a).setFillColor(v), color);
    }

    /** 複数テキストメモ・手書きの不透明度変更（1 Undo）。 */
    public void changeOpacityAll(List<PdfAnnotationObject> targets, double opacity) {
        changeAll("不透明度変更", targets,
                a -> a instanceof TextMemoAnnotation memo
                        ? memo.getOpacity() : ((InkAnnotation) a).getOpacity(),
                (a, v) -> {
                    if (a instanceof TextMemoAnnotation memo) {
                        memo.setOpacity(v);
                    } else {
                        ((InkAnnotation) a).setOpacity(v);
                    }
                }, opacity);
    }

    /** 複数テキストメモ・画像の90度回転（1 Undo）。 */
    public void rotate90All(List<PdfAnnotationObject> targets) {
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            if (target instanceof TextMemoAnnotation memo) {
                commands.add(new PropertyChangeCommand("回転",
                        memo::rotateBy90, memo::rotateByMinus90));
            } else if (target instanceof ImageAnnotation image) {
                double old = image.getRotation();
                commands.add(new PropertyChangeCommand("回転",
                        () -> {
                            image.setRotation((old + 90) % 360);
                            image.swapBounds();
                        },
                        () -> {
                            image.setRotation(old);
                            image.swapBounds();
                        }));
            }
        }
        executeAll(commands, "回転");
    }

    /** 複数直線の回転（1 Undo）。 */
    public void rotateLinesAll(List<PdfAnnotationObject> targets, double degrees) {
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            if (target instanceof LineAnnotation line) {
                commands.add(new PropertyChangeCommand("回転",
                        () -> line.rotate(degrees),
                        () -> line.rotate(-degrees)));
            }
        }
        executeAll(commands, "回転");
    }

    /** 複数直線の始点・終点エンディング変更（1 Undo）。 */
    public void changeLineEndingsAll(List<PdfAnnotationObject> targets,
            LineEnding start, LineEnding end) {
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            if (target instanceof LineAnnotation line) {
                LineEnding oldStart = line.getStartEnding();
                LineEnding oldEnd = line.getEndEnding();
                if (oldStart == start && oldEnd == end) {
                    continue;
                }
                commands.add(new PropertyChangeCommand("矢印スタイル変更",
                        () -> line.setEndings(start, end),
                        () -> line.setEndings(oldStart, oldEnd)));
            }
        }
        executeAll(commands, "矢印スタイル変更");
    }

    /** 複数画像の拡大縮小（1 Undo）。 */
    public void scaleImageAll(List<PdfAnnotationObject> targets, double factor) {
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            if (target instanceof ImageAnnotation image) {
                commands.add(new PropertyChangeCommand("拡大縮小",
                        () -> image.scale(factor),
                        () -> image.scale(1 / factor)));
            }
        }
        executeAll(commands, "拡大縮小");
    }

    /**
     * 複数 annotation の複製（1 Undo）。元より少し右下へずらして配置し、
     * 複製した annotation をまとめて選択する。
     */
    public List<PdfAnnotationObject> duplicateAll(List<PdfAnnotationObject> targets) {
        List<PdfAnnotationObject> copies = new ArrayList<>();
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            PdfPage page = pageLookup.pageOf(target);
            PdfAnnotationObject copy = target.copy();
            if (page == null || copy == null) {
                continue;
            }
            String duplicateAuthor = currentAuthor();
            if (!duplicateAuthor.isEmpty()) {
                copy.initAuthor(duplicateAuthor);
            }
            Point2D origin = PageCoordinateMapper.toUser(0, 0, page);
            Point2D offset = PageCoordinateMapper.toUser(
                    DUPLICATE_OFFSET, DUPLICATE_OFFSET, page);
            copy.translate(offset.getX() - origin.getX(), offset.getY() - origin.getY());
            commands.add(new DuplicateObjectCommand(page, copy));
            copies.add(copy);
        }
        if (commands.isEmpty()) {
            return List.of();
        }
        executeAll(commands, "複製");
        // 投げ縄選択は同一ページ内のため、複製も同じページにまとめて選択する
        PdfPage page = pageLookup.pageOf(copies.get(0));
        if (page != null) {
            selection.setAll(copies);
            selectionPage.set(page);
        }
        return copies;
    }

    // ----------------------------------------------------------------- misc

    private static float strokeWidthOf(PdfAnnotationObject a) {
        if (a instanceof ShapeAnnotation s) {
            return s.getStrokeWidth();
        }
        if (a instanceof InkAnnotation i) {
            return i.getStrokeWidth();
        }
        return 2f;
    }

    private static void applyStrokeWidth(PdfAnnotationObject a, float width) {
        if (a instanceof ShapeAnnotation s) {
            s.setStrokeWidth(width);
        } else if (a instanceof InkAnnotation i) {
            i.setStrokeWidth(width);
        }
    }

    private void execute(UndoableCommand command) {
        undoManager.execute(command);
        notifyModified();
    }

    private void notifyModified() {
        if (modifiedNotifier != null) {
            modifiedNotifier.run();
        }
    }
}
