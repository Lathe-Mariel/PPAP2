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

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.adapter.PageRenderCache;
import com.ppap2.adapter.PdfAnnotationReader;
import com.ppap2.adapter.PdfAnnotationWriter;
import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.ai.AiAgent;
import com.ppap2.ai.AiReviewItem;
import com.ppap2.ai.AiReviewMark;
import com.ppap2.ai.AiReviewResult;
import com.ppap2.ai.AiReviewService;
import com.ppap2.command.AddAnnotationsCommand;
import com.ppap2.command.CancelWorkCommand;
import com.ppap2.command.CompositeCommand;
import com.ppap2.command.DeleteObjectCommand;
import com.ppap2.command.PageEditCommand;
import com.ppap2.command.UndoManager;
import com.ppap2.command.UndoableCommand;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;
import com.ppap2.service.PageCoordinateMapper;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * アプリケーション全体を統括する ViewModel。
 * PDFの読込・保存・ViewModel間連携を担当する。
 */
public final class MainViewModel implements AutoCloseable, AnnotationViewModel.PageLookup {

    /**
     * 一覧（赤入れ一覧・作業一覧）の1行分（改修）。
     *
     * @param pageIndex  0始まりのページ番号
     * @param annotation 対象の注釈オブジェクト
     * @param typeLabel  種別の表示名（コメント・テキスト・ハイライト等）
     * @param summary    一覧に表示する補足（本文・行数など。無い場合は空文字列）
     */
    public record AnnotationEntry(int pageIndex, PdfAnnotationObject annotation,
            String typeLabel, String summary, boolean deleted,
            List<PdfAnnotationObject> members) {

        /** 通常の（存在する）annotation の行。 */
        public AnnotationEntry(int pageIndex, PdfAnnotationObject annotation,
                String typeLabel, String summary) {
            this(pageIndex, annotation, typeLabel, summary, false);
        }

        /** 単体 annotation の行（メンバーは自分自身）。 */
        public AnnotationEntry(int pageIndex, PdfAnnotationObject annotation,
                String typeLabel, String summary, boolean deleted) {
            this(pageIndex, annotation, typeLabel, summary, deleted,
                    List.of(annotation));
        }

        /** グループの行か（複数メンバー）。 */
        public boolean isGroup() {
            return members.size() > 1;
        }
    }

    private final PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
    private final PageRenderCache renderCache = new PageRenderCache(adapter);
    private final TextRectangleExtractor textExtractor = new TextRectangleExtractor();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ppap2-io");
        t.setDaemon(true);
        return t;
    });
    /** AI校正（改修）。実行中も通常作業を続けられるよう専用スレッドで動かす。 */
    private final AiReviewService aiService = new AiReviewService();
    private final BooleanProperty aiWorking = new SimpleBooleanProperty(false);
    /** AI校正の失敗理由（MainView がエラーダイアログを表示してクリアする）。 */
    private final StringProperty aiErrorMessage = new SimpleStringProperty("");
    /** 文書切り替え時などに古い AI 応答を捨てるための識別子。 */
    private long aiRequestSequence;
    /** 現在の AI 校正を表示するターミナル（改修）。 */
    private final ObjectProperty<AiTerminalSession> aiTerminalSession =
            new SimpleObjectProperty<>();

    private final PdfViewerViewModel viewer = new PdfViewerViewModel();
    private final UndoManager undoManager = new UndoManager();
    private final UndoRedoViewModel undoRedo = new UndoRedoViewModel(undoManager);
    private final ToolPanelViewModel toolPanel = new ToolPanelViewModel();
    private final AnnotationViewModel annotations =
            new AnnotationViewModel(undoManager, this, this::markModified);
    private final PageEditorViewModel pageEditor = new PageEditorViewModel(undoManager, viewer);
    private final SearchViewModel search = new SearchViewModel(viewer, textExtractor);
    /** 赤入れ一覧（全ページの追記項目。改修）。 */
    private final ObservableList<AnnotationEntry> redlines = FXCollections.observableArrayList();
    /** 作業一覧（ファイルを開いてから編集した項目。改修。永続化しない）。 */
    private final ObservableList<AnnotationEntry> workItems = FXCollections.observableArrayList();
    /** セッション内で編集した annotation（ドキュメントから消えたものは除外）。 */
    private final Set<PdfAnnotationObject> editedAnnotations = new LinkedHashSet<>();
    /** セッション開始時（読込時・ページ追加時）の annotation 状態の複製（改修）。 */
    private final Map<PdfAnnotationObject, PdfAnnotationObject> originalSnapshots =
            new IdentityHashMap<>();
    /** セッション中に生成した annotation（改修）。 */
    private final Set<PdfAnnotationObject> createdAnnotations =
            Collections.newSetFromMap(new IdentityHashMap<>());
    /** 作業一覧の「取り消し」で作業前に戻した annotation（再編集まで一覧から除外・改修）。 */
    private final Set<PdfAnnotationObject> canceledAnnotations =
            Collections.newSetFromMap(new IdentityHashMap<>());
    /** 削除された annotation の作業一覧情報（復元位置付き・改修）。 */
    private final Map<PdfAnnotationObject, DeletedEntry> deletedAnnotations =
            new LinkedHashMap<>();

    // ------------------------------------------------- 参照オーバレイ / AI校正レイヤ

    /** 参照オーバレイとして読み込んだ PDF（書き出しはしない・改修）。 */
    private PdfDocument referenceDocument;
    /** 参照オーバレイの読み込み元ファイル（表示用・改修）。 */
    private Path referenceFile;
    /** 「参照」タブに表示する参照PDFの annotation（作業用の複製・改修）。 */
    private final ObservableList<AnnotationEntry> referenceItems =
            FXCollections.observableArrayList();
    /** 「AI校正」タブに表示する AI 校正結果（作業用モデル・改修）。 */
    private final ObservableList<AnnotationEntry> aiItems =
            FXCollections.observableArrayList();
    /** 参照オーバレイで選択中のオブジェクト（改修）。 */
    private final ObservableList<PdfAnnotationObject> referenceSelection =
            FXCollections.observableArrayList();
    /** AI校正レイヤで選択中のオブジェクト（改修）。 */
    private final ObservableList<PdfAnnotationObject> aiSelection =
            FXCollections.observableArrayList();
    /** 現在のPDFへ反映済みの参照オブジェクト（再反映を防ぐ・改修）。 */
    private final Set<PdfAnnotationObject> appliedReference =
            Collections.newSetFromMap(new IdentityHashMap<>());
    /** 現在のPDFへ反映済みの AI 校正オブジェクト（改修）。 */
    private final Set<PdfAnnotationObject> appliedAi =
            Collections.newSetFromMap(new IdentityHashMap<>());
    /** AI校正オブジェクトに対応する指摘（透過ウィンドウの校正記号描画用・改修）。 */
    private final Map<PdfAnnotationObject, AiReviewItem> aiItemsByModel =
            new IdentityHashMap<>();
    /** 参照・AI校正レイヤの表示状態（反映・削除・読み込み）の変更回数（改修）。 */
    private final IntegerProperty overlayRevision = new SimpleIntegerProperty(0);

    // ------------------------------------------ 赤入れ一覧の表示リンク（改修）
    /** 赤入れ一覧の絞り込みと PDF ビューワの表示を連動するか（赤入れ一覧のアイコンで切替）。 */
    private final BooleanProperty redlineViewLink =
            new SimpleBooleanProperty(AppPreferences.loadRedlineViewLink(false));
    /** 表示リンク ON のとき PDF に表示するオブジェクト（null は全表示）。 */
    private final ObjectProperty<Set<PdfAnnotationObject>> editVisibleAnnotations =
            new SimpleObjectProperty<>(null);
    private final ObjectProperty<Set<PdfAnnotationObject>> referenceVisibleAnnotations =
            new SimpleObjectProperty<>(null);
    private final ObjectProperty<Set<PdfAnnotationObject>> aiVisibleAnnotations =
            new SimpleObjectProperty<>(null);

    /** 削除された annotation の作業一覧エントリ。 */
    private record DeletedEntry(PdfPage page, PdfAnnotationObject annotation, int position) {
    }
    /** リンタワード一覧（仕様16: 最大20件。永続化せずセッション内のみで管理）。 */
    private final ObservableList<LinterWord> linterWords = FXCollections.observableArrayList();
    private static final int MAX_LINTER_WORDS = 20;
    private final ObservableList<Path> recentFiles =
            FXCollections.observableArrayList(AppPreferences.loadRecentFiles());
    private final ObjectProperty<Path> currentFile = new SimpleObjectProperty<>();
    private final BooleanProperty modified = new SimpleBooleanProperty(false);
    private final BooleanProperty loading = new SimpleBooleanProperty(false);
    private final StringProperty statusMessage = new SimpleStringProperty("PDFを開いてください（ドラッグ＆ドロップ可）");
    /** 直近の保存失敗のユーザー向け説明（エラーダイアログ用・改修）。 */
    private String lastSaveError = "";
    private final StringProperty textInfoStatus = new SimpleStringProperty("");
    /** ページ構造の変更回数（挿入・削除・回転・複製・並べ替え・結合・分割で増加）。 */
    private final IntegerProperty structureVersion = new SimpleIntegerProperty(0);
    /** テキスト状態チェックの最新リクエスト識別子。 */
    private int textCheckToken;
    /** 文字色が青色範囲内のテキストボックスの件数（タイトルバー表示・改修）。 */
    private final IntegerProperty blueTextCount = new SimpleIntegerProperty(0);
    /** 色相判定の許容誤差（度・改修）。 */
    private static final double BLUE_HUE_TOLERANCE = 0.5;
    /** 色相を持たない無彩色（黒・白・灰色）を除外する彩度のしきい値（改修）。 */
    private static final double BLUE_HUE_MIN_SATURATION = 0.01;

    public MainViewModel() {
        // コマンド実行（Undo/Redo 含む）後に赤入れ一覧・作業一覧を更新する
        undoManager.setAfterCommandListener(this::refreshAfterCommand);
        // AI校正結果が変わったら「AI校正」タブの一覧・レイヤを作り直す（改修）
        viewer.aiReviewResultProperty().addListener(
                (o, oldResult, newResult) -> refreshAiItems());
        // PDF側で annotation を選択したら、参照・AI校正レイヤの選択は解除する
        // （Delete キーが直近に選んだオブジェクトを削除するようにする・改修）
        annotations.getSelection().addListener(
                (javafx.collections.ListChangeListener<PdfAnnotationObject>) change -> {
                    if (!annotations.getSelection().isEmpty()) {
                        clearOverlaySelections();
                    }
                });
        // 改修: 生成するオブジェクトへ設定の作成者名を付与する
        annotations.setAuthorSupplier(toolPanel::getAuthor);
        // 改修: ツールを切り替えたら、PDF上で選択中のオブジェクトをすべて選択解除する
        // （画像ツールは配置後も選択されたままなので、手動で他ツールへ切り替えたときに解除する）
        // ただし「選択」ツール・「投げ縄」ツールから切り替えた場合は、アノテーションの
        // 選択状態（複数選択を含む）を保持する（改修）。
        toolPanel.selectedToolProperty().addListener((o, oldTool, newTool) -> {
            if (newTool == null) {
                return;
            }
            if (oldTool == ToolType.SELECT || oldTool == ToolType.LASSO) {
                return;
            }
            annotations.select(null, null);
        });
    }

    public PdfViewerViewModel getViewer() {
        return viewer;
    }

    public UndoRedoViewModel getUndoRedo() {
        return undoRedo;
    }

    public ToolPanelViewModel getToolPanel() {
        return toolPanel;
    }

    public AnnotationViewModel getAnnotations() {
        return annotations;
    }

    /** ページ編集（仕様21）。 */
    public PageEditorViewModel getPageEditor() {
        return pageEditor;
    }

    /** 検索・リンタ検索（仕様3・16）。 */
    public SearchViewModel getSearch() {
        return search;
    }

    /** ページ構造の変更回数。View側はこの値の変化でレイアウト・サムネイルを再構築する。 */
    public IntegerProperty structureVersionProperty() {
        return structureVersion;
    }

    public ObservableList<LinterWord> getLinterWords() {
        return linterWords;
    }

    /** リンタワードを追加する（仕様16: 重複は無視、上限20件で末尾を切り詰め。保存はしない）。 */
    public void addLinterWord(String word) {
        String w = word == null ? "" : word.strip();
        if (w.isBlank() || linterWords.stream().anyMatch(x -> x.getWord().equals(w))) {
            return;
        }
        linterWords.add(0, new LinterWord(w, null));
        while (linterWords.size() > MAX_LINTER_WORDS) {
            linterWords.remove(linterWords.size() - 1);
        }
    }

    /** リンタワードを削除する。 */
    public void removeLinterWord(String word) {
        if (word != null) {
            linterWords.removeIf(x -> x.getWord().equals(word));
        }
    }

    /** リンタワードのハイライト色を変更する（仕様16: ワードごとに設定可能）。 */
    public void setLinterWordColor(String word, javafx.scene.paint.Color color) {
        if (word == null || color == null) {
            return;
        }
        for (int i = 0; i < linterWords.size(); i++) {
            LinterWord current = linterWords.get(i);
            if (current.getWord().equals(word)) {
                // LinterWord の色は不変なので同位置に置き換える（ON/OFF は引き継ぐ）
                linterWords.set(i, new LinterWord(word, color, current.isEnabled()));
                break;
            }
        }
    }

    /** リンタワードのON/OFFを切り替える（改修）。 */
    public void setLinterWordEnabled(String word, boolean enabled) {
        if (word == null) {
            return;
        }
        for (LinterWord w : linterWords) {
            if (w.getWord().equals(word)) {
                w.setEnabled(enabled);
                return;
            }
        }
    }

    private void refreshAfterCommand(UndoableCommand command) {
        PdfDocument doc = viewer.getDocument();
        if (command instanceof PageEditCommand) {
            // 改修: ページ編集も未保存変更として扱う（終了・閉じる時の警告対象）
            markModified();
            // ページ構造が変わった操作: ページ数・表示・サムネイル・各種キャッシュを更新
            annotations.select(null, null);
            viewer.refreshPageCount();
            textExtractor.invalidate();
            if (doc != null) {
                renderCache.invalidateDocument(doc.getId());
                // 追加されたページの annotation を作業前状態として記録する
                captureMissingSnapshots(doc);
            }
            search.clearAll();
            // ページ構成・回転が変わると AI校正結果の座標が合わなくなるため消す（改修）
            cancelAiProofreading();
            structureVersion.set(structureVersion.get() + 1);
        }
        if (doc != null) {
            // 削除操作を作業一覧へ反映する（改修）
            trackDeletions(command, doc);
            // 削除の取り消し（復元）の Undo/Redo を削除一覧へ反映する
            trackRestoreCancel(command);
            // 「取り消し」で作業前に戻したオブジェクトは再編集まで一覧から除外する
            registerCanceled(command);
        }
        refreshWorkItems();
        refreshRedlines();
        refreshBlueTextCount();
        // ページ間移動の Undo/Redo 後も選択ページを正しく保つ（改修）
        annotations.refreshSelectionPage();
    }

    /** 削除コマンド（CompositeCommand 内も含む）の対象を作業一覧へ記録する（改修）。 */
    private void trackDeletions(UndoableCommand command, PdfDocument doc) {
        if (command instanceof DeleteObjectCommand delete) {
            PdfPage page = delete.getPage();
            if (!doc.getPages().contains(page)) {
                return;
            }
            List<PdfAnnotationObject> targets = delete.getTargets();
            List<Integer> positions = delete.getInsertPositions();
            for (int i = 0; i < targets.size(); i++) {
                PdfAnnotationObject target = targets.get(i);
                if (page.getAnnotations().contains(target)) {
                    // Undo/Redo で元に戻った → 削除一覧から外す
                    deletedAnnotations.remove(target);
                } else {
                    int position = i < positions.size() ? positions.get(i) : -1;
                    deletedAnnotations.put(target,
                            new DeletedEntry(page, target, position));
                }
            }
        } else if (command instanceof CompositeCommand composite) {
            for (UndoableCommand child : composite.getCommands()) {
                trackDeletions(child, doc);
            }
        }
    }

    /** 削除の取り消し（RESTORE）の Undo/Redo を削除一覧へ反映する（改修）。 */
    private void trackRestoreCancel(UndoableCommand command) {
        if (command instanceof CompositeCommand composite) {
            for (UndoableCommand child : composite.getCommands()) {
                trackRestoreCancel(child);
            }
            return;
        }
        if (!(command instanceof CancelWorkCommand cancel)
                || cancel.getMode() != CancelWorkCommand.Mode.RESTORE) {
            return;
        }
        PdfPage page = cancel.getPage();
        PdfAnnotationObject target = cancel.getTarget();
        if (page.getAnnotations().contains(target)) {
            // execute（復元）: 削除一覧から外す
            deletedAnnotations.remove(target);
        } else {
            // undo（元に戻す）: 削除一覧へ戻す
            deletedAnnotations.put(target,
                    new DeletedEntry(page, target, cancel.getPosition()));
        }
    }

    /** REVERT で差し替えたモデルを「作業取り消し済み」として記録する（改修）。 */
    private void registerCanceled(UndoableCommand command) {
        if (command instanceof CompositeCommand composite) {
            for (UndoableCommand child : composite.getCommands()) {
                registerCanceled(child);
            }
            return;
        }
        if (!(command instanceof CancelWorkCommand cancel)
                || cancel.getMode() != CancelWorkCommand.Mode.REVERT) {
            return;
        }
        PdfAnnotationObject restored = cancel.getRestored();
        PdfDocument doc = viewer.getDocument();
        if (restored == null || doc == null || !isPresent(doc, restored)) {
            return;
        }
        if (canceledAnnotations.add(restored)) {
            // 差し替え後のモデルにも作業前スナップショットを引き継ぐ
            // （再度編集して「取り消し」できるようにする）
            if (cancel.getSnapshot() != null) {
                originalSnapshots.put(restored, cancel.getSnapshot());
            }
            // 再編集されたら作業一覧へ戻す
            restored.addChangeListener(() -> {
                if (canceledAnnotations.remove(restored)) {
                    refreshWorkItems();
                }
            });
        }
    }

    @Override
    public PdfPage pageOf(PdfAnnotationObject annotation) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            return null;
        }
        for (PdfPage page : doc.getPages()) {
            if (page.getAnnotations().contains(annotation)) {
                return page;
            }
        }
        return null;
    }

    /** 赤入れ一覧（全ページの追記項目、ページ順・作成順）。 */
    public ObservableList<AnnotationEntry> getRedlines() {
        return redlines;
    }

    // ------------------------------------------ アノテーションのコピー＆ペースト

    /** 選択中の annotation をコピーする（編集レイヤ）。 */
    public void copyAnnotations() {
        annotations.copySelectionToClipboard();
    }

    /** 選択中の annotation を切り取る（コピーして削除・1 Undo）。 */
    public void cutAnnotations() {
        annotations.cutSelectionToClipboard();
    }

    /**
     * クリップボードの annotation を現在ページへ貼り付ける（1 Undo）。
     * 分割表示では最後にフォーカスしたビューのページを使う。
     */
    public void pasteAnnotations() {
        PdfDocument doc = viewer.getDocument();
        ViewerState state = viewer.getActiveState();
        if (doc == null || state == null) {
            return;
        }
        int pageIndex = state.getPage() - 1;
        if (pageIndex < 0 || pageIndex >= doc.getPageCount()) {
            return;
        }
        annotations.pasteFromClipboard(doc.getPage(pageIndex));
    }

    // ------------------------------------------ 赤入れ一覧の表示リンク（改修）

    /** 赤入れ一覧の絞り込みと PDF ビューワの表示を連動するか。 */
    public BooleanProperty redlineViewLinkProperty() {
        return redlineViewLink;
    }

    public boolean isRedlineViewLink() {
        return redlineViewLink.get();
    }

    /** 表示リンクの ON/OFF を設定する。OFF にしたら全オブジェクトを表示へ戻す。 */
    public void setRedlineViewLink(boolean enabled) {
        redlineViewLink.set(enabled);
        if (!enabled) {
            clearRedlineVisibleAnnotations();
        }
        AppPreferences.saveRedlineViewLink(enabled);
    }

    /** 編集タブ（現在の PDF）で表示するオブジェクト（null は全表示）。 */
    public ObjectProperty<Set<PdfAnnotationObject>> editVisibleAnnotationsProperty() {
        return editVisibleAnnotations;
    }

    /** 参照タブのオーバレイで表示するオブジェクト（null は全表示）。 */
    public ObjectProperty<Set<PdfAnnotationObject>> referenceVisibleAnnotationsProperty() {
        return referenceVisibleAnnotations;
    }

    /** AI校正タブのオーバレイで表示するオブジェクト（null は全表示）。 */
    public ObjectProperty<Set<PdfAnnotationObject>> aiVisibleAnnotationsProperty() {
        return aiVisibleAnnotations;
    }

    /** 編集タブの絞り込み結果を PDF の表示対象にする（null は全表示）。 */
    public void setEditVisibleAnnotations(Collection<PdfAnnotationObject> visible) {
        editVisibleAnnotations.set(identitySet(visible));
    }

    /** 参照タブの絞り込み結果を参照オーバレイの表示対象にする（null は全表示）。 */
    public void setReferenceVisibleAnnotations(Collection<PdfAnnotationObject> visible) {
        referenceVisibleAnnotations.set(identitySet(visible));
    }

    /** AI校正タブの絞り込み結果を AI校正レイヤの表示対象にする（null は全表示）。 */
    public void setAiVisibleAnnotations(Collection<PdfAnnotationObject> visible) {
        aiVisibleAnnotations.set(identitySet(visible));
    }

    /** 表示リンクの制限を解除し、すべてのオブジェクトを表示する。 */
    public void clearRedlineVisibleAnnotations() {
        editVisibleAnnotations.set(null);
        referenceVisibleAnnotations.set(null);
        aiVisibleAnnotations.set(null);
    }

    /** 編集タブの表示リンクで、この annotation を表示するか。 */
    public boolean isEditAnnotationVisible(PdfAnnotationObject annotation) {
        return allows(editVisibleAnnotations.get(), annotation);
    }

    /** 参照タブの表示リンクで、この annotation を表示するか。 */
    public boolean isReferenceAnnotationVisible(PdfAnnotationObject annotation) {
        return allows(referenceVisibleAnnotations.get(), annotation);
    }

    /** AI校正タブの表示リンクで、この annotation を表示するか。 */
    public boolean isAiAnnotationVisible(PdfAnnotationObject annotation) {
        return allows(aiVisibleAnnotations.get(), annotation);
    }

    /** 表示対象の集合（annotation は同一性で比較する）。null は制限なし。 */
    private static Set<PdfAnnotationObject> identitySet(
            Collection<PdfAnnotationObject> visible) {
        if (visible == null) {
            return null;
        }
        Set<PdfAnnotationObject> set = Collections.newSetFromMap(new IdentityHashMap<>());
        set.addAll(visible);
        return Collections.unmodifiableSet(set);
    }

    private static boolean allows(Set<PdfAnnotationObject> visible,
            PdfAnnotationObject annotation) {
        return visible == null || (annotation != null && visible.contains(annotation));
    }

    /**
     * 作業一覧（ファイルを開いてから編集・削除した項目、ページ順）。
     * 削除したオブジェクトは {@link AnnotationEntry#deleted()} が true の行として残る。
     * セッション内のみで管理し、永続化しない。
     */
    public ObservableList<AnnotationEntry> getWorkItems() {
        return workItems;
    }

    // ------------------------------------------------- 参照オーバレイ / AI校正レイヤ

    /** 「参照」タブに表示する参照PDFの annotation（改修）。 */
    public ObservableList<AnnotationEntry> getReferenceItems() {
        return referenceItems;
    }

    /** 「AI校正」タブに表示する AI 校正結果の annotation（改修）。 */
    public ObservableList<AnnotationEntry> getAiItems() {
        return aiItems;
    }

    /** 参照オーバレイで選択中のオブジェクト（改修）。 */
    public ObservableList<PdfAnnotationObject> getReferenceSelection() {
        return referenceSelection;
    }

    /** AI校正レイヤで選択中のオブジェクト（改修）。 */
    public ObservableList<PdfAnnotationObject> getAiSelection() {
        return aiSelection;
    }

    /** 参照・AI校正レイヤの表示状態の変更回数（View の再描画用・改修）。 */
    public IntegerProperty overlayRevisionProperty() {
        return overlayRevision;
    }

    public int getOverlayRevision() {
        return overlayRevision.get();
    }

    /** 参照・AI校正レイヤを再構築する（設定変更の反映用・改修）。 */
    public void refreshOverlayLayers() {
        bumpOverlayRevision();
    }

    /** 参照オーバレイとして読み込んだファイル（未読込なら null・改修）。 */
    public Path getReferenceFile() {
        return referenceFile;
    }

    /** 参照オブジェクトを現在のPDFへ反映済みか（改修）。 */
    public boolean isReferenceApplied(PdfAnnotationObject annotation) {
        return annotation != null && appliedReference.contains(annotation);
    }

    /** AI校正オブジェクトを現在のPDFへ反映済みか（改修）。 */
    public boolean isAiApplied(PdfAnnotationObject annotation) {
        return annotation != null && appliedAi.contains(annotation);
    }

    /** AI校正オブジェクトに対応する指摘（透過ウィンドウ描画用・改修）。 */
    public AiReviewItem getAiReviewItem(PdfAnnotationObject annotation) {
        return annotation == null ? null : aiItemsByModel.get(annotation);
    }

    /**
     * 「参照オーバレイにPDFを読み込み」で参照PDFを読み込む（改修）。
     *
     * <p>読み込んだ PDF は表示専用で、保存・書き出しは行わない。各 annotation は
     * 現在の PDF の同じページへ重ねて表示するための作業用モデルへ複製する。</p>
     */
    public void loadReferenceOverlay(Path path) {
        if (path == null) {
            return;
        }
        if (viewer.getDocument() == null) {
            statusMessage.set("参照オーバレイを読み込むPDFを開いてください");
            return;
        }
        statusMessage.set("参照PDFを読み込み中: " + path.getFileName());
        ioExecutor.execute(() -> {
            PdfDocument loaded = null;
            try {
                loaded = adapter.load(path);
                new PdfAnnotationReader().read(loaded);
                PdfDocument reference = loaded;
                Platform.runLater(() -> applyReferenceDocument(reference, path));
            } catch (Exception e) {
                if (loaded != null) {
                    try {
                        loaded.getPdDocument().close();
                    } catch (Exception ignore) {
                        // 失敗した参照PDFのクローズ失敗は無視
                    }
                }
                Platform.runLater(() -> statusMessage.set(
                        "参照PDFの読み込みに失敗しました: " + path.getFileName()));
            }
        });
    }

    /** 読み込んだ参照PDFを現在の文書へ適用する（FXスレッド・改修）。 */
    private void applyReferenceDocument(PdfDocument reference, Path path) {
        if (viewer.getDocument() == null) {
            // 読み込み中に PDF が閉じられた場合は参照PDFを破棄する
            try {
                reference.getPdDocument().close();
            } catch (Exception ignore) {
                // 破棄失敗は無視
            }
            return;
        }
        closeReferenceDocument();
        referenceDocument = reference;
        referenceFile = path;
        // 読み込み直後は参照オーバレイを表示する（改修）
        viewer.setReferenceOverlayVisible(true);
        appliedReference.clear();
        referenceSelection.clear();
        buildReferenceItems();
        // 表示用モデルは複製済みのため、参照PDFは閉じてファイルを解放する。
        // （参照PDFへの書き出しは行わない）
        closeReferenceDocument();
        bumpOverlayRevision();
        statusMessage.set("参照オーバレイを読み込みました: " + path.getFileName());
    }

    /** 参照PDFの annotation から「参照」タブ・レイヤの項目を作る（改修）。 */
    public void buildReferenceItems() {
        appliedReference.clear();
        PdfDocument doc = viewer.getDocument();
        if (referenceDocument == null || doc == null) {
            referenceItems.clear();
            return;
        }
        List<AnnotationEntry> built = new ArrayList<>();
        int pageCount = Math.min(referenceDocument.getPageCount(), doc.getPageCount());
        for (int i = 0; i < pageCount; i++) {
            PdfPage referencePage = referenceDocument.getPage(i);
            PdfPage targetPage = doc.getPage(i);
            for (PdfAnnotationObject source : referencePage.getAnnotations()) {
                if (source instanceof UnsupportedAnnotation) {
                    continue;
                }
                PdfAnnotationObject copy = importReferenceAnnotation(
                        source, referencePage, targetPage);
                if (copy != null) {
                    built.add(new AnnotationEntry(i, copy,
                            entryTypeLabel(copy), entrySummary(copy)));
                }
            }
        }
        // 一覧のリスナへ1回で通知する
        referenceItems.setAll(built);
    }

    /** 参照PDFの annotation を現在のページ座標系へ複製する（改修）。 */
    static PdfAnnotationObject importReferenceAnnotation(PdfAnnotationObject source,
            PdfPage sourcePage, PdfPage targetPage) {
        PdfAnnotationObject copy = source.copy();
        if (copy == null) {
            return null;
        }
        if (source instanceof HighlightAnnotation highlight
                && copy instanceof HighlightAnnotation copyHighlight) {
            copyHighlight.setQuads(transformQuads(highlight.getQuads(),
                    sourcePage, targetPage));
        } else if (source instanceof StrikeoutAnnotation strikeout
                && copy instanceof StrikeoutAnnotation copyStrikeout) {
            copyStrikeout.setQuads(transformQuads(strikeout.getQuads(),
                    sourcePage, targetPage));
        } else if (source instanceof LineAnnotation line
                && copy instanceof LineAnnotation copyLine) {
            copyLine.setEndpoints(
                    transformPoint(line.getStart(), sourcePage, targetPage),
                    transformPoint(line.getEnd(), sourcePage, targetPage));
        } else if (source instanceof InkAnnotation ink
                && copy instanceof InkAnnotation copyInk) {
            copyInk.replaceStrokes(transformStrokes(ink, sourcePage, targetPage));
        } else {
            copy.setBounds(transformRect(source.getBounds(), sourcePage, targetPage));
        }
        return copy;
    }

    /** ユーザー空間の矩形を別ページのユーザー空間へ写す（改修）。 */
    static Rectangle2D transformRect(Rectangle2D rect, PdfPage sourcePage,
            PdfPage targetPage) {
        Rectangle2D display = PageCoordinateMapper.rectToDisplay(rect, sourcePage);
        return PageCoordinateMapper.rectToUser(display, targetPage);
    }

    private static List<Rectangle2D> transformQuads(List<Rectangle2D> quads,
            PdfPage sourcePage, PdfPage targetPage) {
        List<Rectangle2D> result = new ArrayList<>(quads.size());
        for (Rectangle2D quad : quads) {
            result.add(transformRect(quad, sourcePage, targetPage));
        }
        return result;
    }

    private static Point2D transformPoint(Point2D point, PdfPage sourcePage,
            PdfPage targetPage) {
        Point2D display = PageCoordinateMapper.toDisplay(
                point.getX(), point.getY(), sourcePage);
        return PageCoordinateMapper.toUser(display.getX(), display.getY(), targetPage);
    }

    private static List<InkStroke> transformStrokes(InkAnnotation ink,
            PdfPage sourcePage, PdfPage targetPage) {
        List<InkStroke> result = new ArrayList<>(ink.getStrokes().size());
        for (InkStroke stroke : ink.getStrokes()) {
            InkStroke transformed = new InkStroke();
            for (InkPoint point : stroke.getPoints()) {
                Point2D target = transformPoint(
                        new Point2D(point.getX(), point.getY()), sourcePage, targetPage);
                transformed.addPoint(new InkPoint(
                        target.getX(), target.getY(), point.getPressure()));
            }
            result.add(transformed);
        }
        return result;
    }

    /**
     * 「参照」タブ・参照レイヤで選択された項目へジャンプする（改修）。
     * PDF 側の annotation 選択は解除し、参照レイヤの選択として扱う。
     */
    public void selectReferenceEntries(List<AnnotationEntry> entries,
            AnnotationEntry anchor) {
        List<PdfAnnotationObject> models = new ArrayList<>();
        for (AnnotationEntry entry : entries) {
            models.add(entry.annotation());
        }
        annotations.select(null, null);
        aiSelection.clear();
        referenceSelection.setAll(models);
        revealOverlayEntry(anchor);
    }

    /** AI校正タブ・レイヤで選択された項目へジャンプする（改修）。 */
    public void selectAiEntries(List<AnnotationEntry> entries, AnnotationEntry anchor) {
        List<PdfAnnotationObject> models = new ArrayList<>();
        for (AnnotationEntry entry : entries) {
            models.add(entry.annotation());
        }
        annotations.select(null, null);
        referenceSelection.clear();
        aiSelection.setAll(models);
        revealOverlayEntry(anchor);
    }

    /** 透過ウィンドウのクリックで参照オブジェクトを選択する（改修）。 */
    public void selectReferenceObject(PdfAnnotationObject annotation) {
        annotations.select(null, null);
        aiSelection.clear();
        referenceSelection.setAll(annotation);
    }

    /** 透過ウィンドウのクリックで AI校正オブジェクトを選択する（改修）。 */
    public void selectAiObject(PdfAnnotationObject annotation) {
        annotations.select(null, null);
        referenceSelection.clear();
        aiSelection.setAll(annotation);
    }

    /** 参照・AI校正レイヤの選択を解除する（改修）。 */
    public void clearOverlaySelections() {
        if (referenceSelection.isEmpty() && aiSelection.isEmpty()) {
            return;
        }
        referenceSelection.clear();
        aiSelection.clear();
    }

    /** 選択されたアンカーのページへ移動し、表示範囲をビューへ要求する（改修）。 */
    private void revealOverlayEntry(AnnotationEntry anchor) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null || anchor == null
                || anchor.pageIndex() < 0 || anchor.pageIndex() >= doc.getPageCount()) {
            return;
        }
        viewer.goToPage(anchor.pageIndex() + 1);
        Rectangle2D display = PageCoordinateMapper.rectToDisplay(
                anchor.annotation().getBounds(), doc.getPage(anchor.pageIndex()));
        if (display != null) {
            viewer.requestReveal(anchor.pageIndex(), display);
        }
    }

    /**
     * 参照オブジェクトを現在の PDF へ反映する（1 Undo・作業一覧へ追加・改修）。
     *
     * @return 反映できたら true（反映済み・文書なし・対象外は false）
     */
    public boolean applyReferenceEntry(AnnotationEntry entry) {
        return applyOverlayEntry(entry, appliedReference, "参照オブジェクト反映");
    }

    /** AI校正オブジェクトを現在の PDF へ反映する（1 Undo・改修）。 */
    public boolean applyAiEntry(AnnotationEntry entry) {
        return applyOverlayEntry(entry, appliedAi, "AI校正オブジェクト反映");
    }

    private boolean applyOverlayEntry(AnnotationEntry entry,
            Set<PdfAnnotationObject> applied, String description) {
        if (entry == null || entry.annotation() == null
                || applied.contains(entry.annotation())) {
            return false;
        }
        PdfDocument doc = viewer.getDocument();
        int pageIndex = entry.pageIndex();
        if (doc == null || pageIndex < 0 || pageIndex >= doc.getPageCount()) {
            return false;
        }
        PdfAnnotationObject copy = entry.annotation().copy();
        if (copy == null) {
            return false;
        }
        undoManager.execute(new AddAnnotationsCommand(
                doc.getPage(pageIndex), List.of(copy), description));
        applied.add(entry.annotation());
        markModified();
        bumpOverlayRevision();
        return true;
    }

    /** 参照オブジェクトを削除する（PDF・作業一覧とは連携しない・改修）。 */
    public void deleteReferenceEntries(List<AnnotationEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        for (AnnotationEntry entry : entries) {
            referenceItems.remove(entry);
            appliedReference.remove(entry.annotation());
            referenceSelection.remove(entry.annotation());
        }
        bumpOverlayRevision();
    }

    /** AI校正オブジェクトを削除する（PDF・作業一覧とは連携しない・改修）。 */
    public void deleteAiEntries(List<AnnotationEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        for (AnnotationEntry entry : entries) {
            aiItems.remove(entry);
            appliedAi.remove(entry.annotation());
            aiSelection.remove(entry.annotation());
            aiItemsByModel.remove(entry.annotation());
        }
        bumpOverlayRevision();
    }

    /** 選択中の参照オブジェクトを削除する（改修）。 */
    public void deleteReferenceSelection() {
        deleteReferenceEntries(entriesForModels(referenceItems, referenceSelection));
    }

    /** 選択中の AI校正オブジェクトを削除する（改修）。 */
    public void deleteAiSelection() {
        deleteAiEntries(entriesForModels(aiItems, aiSelection));
    }

    private static List<AnnotationEntry> entriesForModels(
            List<AnnotationEntry> entries, List<PdfAnnotationObject> models) {
        List<AnnotationEntry> result = new ArrayList<>();
        for (AnnotationEntry entry : entries) {
            if (models.contains(entry.annotation())) {
                result.add(entry);
            }
        }
        return result;
    }

    /** AI校正結果から「AI校正」タブの項目とレイヤ用モデルを作る（改修）。 */
    public void refreshAiItems() {
        aiSelection.clear();
        appliedAi.clear();
        aiItemsByModel.clear();
        List<AnnotationEntry> built = new ArrayList<>();
        AiReviewResult result = viewer.getAiReviewResult();
        PdfDocument doc = viewer.getDocument();
        if (result != null && doc != null) {
            for (AiReviewItem item : result.items()) {
                if (item.pageIndex() < 0 || item.pageIndex() >= doc.getPageCount()) {
                    continue;
                }
                PdfAnnotationObject model = createAiAnnotation(item,
                        doc.getPage(item.pageIndex()));
                aiItemsByModel.put(model, item);
                built.add(new AnnotationEntry(item.pageIndex(), model,
                        aiEntryTypeLabel(item.mark()), item.message()));
            }
        }
        // 一覧のリスナへ1回で通知する
        aiItems.setAll(built);
        bumpOverlayRevision();
    }

    /** AI校正の指摘を、反映可能な annotation モデルへ変換する（改修）。 */
    private static PdfAnnotationObject createAiAnnotation(AiReviewItem item,
            PdfPage page) {
        Rectangle2D user = PageCoordinateMapper.rectToUser(item.displayBounds(), page);
        double x = user.getMinX();
        double y = user.getMinY();
        double width = Math.max(8, user.getWidth());
        double height = Math.max(8, user.getHeight());
        Rectangle2D bounds = new Rectangle2D(x, y, width, height);
        Color color = CommentAnnotation.DEFAULT_COLOR;
        if (item.mark() == AiReviewMark.DELETE) {
            StrikeoutAnnotation strikeout = new StrikeoutAnnotation(
                    null, color, 1.5f, 1.0, List.of(bounds));
            strikeout.initAuthor(AI_AUTHOR);
            return strikeout;
        }
        TextMemoAnnotation memo = new TextMemoAnnotation(bounds,
                item.message().isBlank() ? aiEntryTypeLabel(item.mark()) : item.message(),
                color, TextMemoAnnotation.FONT_GOTHIC, 10f);
        memo.initAuthor(AI_AUTHOR);
        return memo;
    }

    /** AI校正で生成する annotation の作成者名（改修）。 */
    private static final String AI_AUTHOR = "AI校正";

    private static String aiEntryTypeLabel(AiReviewMark mark) {
        return switch (mark) {
            case DELETE -> "AI校正（削除）";
            case INSERT -> "AI校正（挿入）";
            case REPLACE -> "AI校正（訂正）";
            case NOTE -> "AI校正（注記）";
            case NONE -> "AI校正";
        };
    }

    private void bumpOverlayRevision() {
        overlayRevision.set(overlayRevision.get() + 1);
    }

    /** 参照PDFを閉じ、参照オーバレイを空にする（改修）。 */
    public void clearReferenceOverlay() {
        closeReferenceDocument();
        referenceDocument = null;
        referenceFile = null;
        referenceItems.clear();
        referenceSelection.clear();
        appliedReference.clear();
        bumpOverlayRevision();
    }

    private void closeReferenceDocument() {
        if (referenceDocument == null) {
            return;
        }
        try {
            referenceDocument.getPdDocument().close();
        } catch (Exception ignore) {
            // 参照PDFのクローズ失敗は無視
        }
        referenceDocument = null;
    }

    // ------------------------------------------------------------- AI校正

    /** AI校正の実行中か（タイトルバー表示・メニュー無効化に使う・改修）。 */
    public BooleanProperty aiWorkingProperty() {
        return aiWorking;
    }

    public boolean isAiWorking() {
        return aiWorking.get();
    }

    /** 現在（または直近）の AI 校正ターミナル（改修）。 */
    public ObjectProperty<AiTerminalSession> aiTerminalSessionProperty() {
        return aiTerminalSession;
    }

    /** AI校正の失敗理由（MainView がダイアログ表示後にクリアする・改修）。 */
    public StringProperty aiErrorMessageProperty() {
        return aiErrorMessage;
    }

    public void clearAiErrorMessage() {
        aiErrorMessage.set("");
    }

    /**
     * 現在開いている PDF を AI エージェントへ渡して校正を依頼する（改修）。
     *
     * <p>処理はバックグラウンドで行うため、応答を待つ間も通常作業ができる。
     * 結果はビューワに重ねて表示するだけで、PDF は編集・保存しない。</p>
     */
    public void startAiProofreading() {
        if (aiWorking.get()) {
            return;
        }
        PdfDocument doc = viewer.getDocument();
        Path file = currentFile.get();
        if (doc == null || file == null) {
            reportAiError("AI校正する PDF ファイルを開いてください。");
            return;
        }
        String selectedName = AppPreferences.loadSelectedAiAgentName();
        AiAgent agent = AppPreferences.loadAiAgents().stream()
                .filter(candidate -> candidate.name().equals(selectedName))
                .findFirst()
                .orElse(null);
        if (agent == null || agent.command().isBlank()) {
            reportAiError("AIエージェントが設定されていません。\n"
                    + "［設定］－［設定］の「AI」タブで AI エージェントを選択し、"
                    + "「設定」ボタンから起動コードを設定してください。");
            return;
        }

        long requestId = ++aiRequestSequence;
        // 実行内容を表示するターミナルを開く（改修）
        AiTerminalSession session = new AiTerminalSession(
                agent.name(), agent.command(), agent.sendAsImages(),
                AppPreferences.loadShowAiTerminal());
        aiTerminalSession.set(session);
        if (agent.correctionMarks()) {
            session.appendSystem("赤入れ: 校正記号（削除・挿入・訂正・注記）で表示します。");
        }
        viewer.clearAiReviewResult();
        aiWorking.set(true);
        statusMessage.set("AI校正を実行中: " + agent.name());
        int pageCount = doc.getPageCount();
        Path pdf = file.toAbsolutePath().normalize();
        // 未保存のページ編集（削除・並べ替え・回転など）がある場合、ディスク上の
        // ファイルは編集前のままなので、AI が返すページ番号とビューワのページ番号が
        // ずれて「ページ番号が範囲外」になる。現在のページ構成を一時ファイルへ
        // 書き出して AI にはそちらを渡す（改修）。
        Path snapshot = null;
        if (modified.get()) {
            try {
                snapshot = Files.createTempFile("ppap2-ai-", ".pdf");
                snapshot.toFile().deleteOnExit();
                adapter.saveSnapshot(doc, snapshot);
                pdf = snapshot;
                session.appendSystem(
                        "未保存の変更を反映した一時 PDF で校正します。");
            } catch (IOException | RuntimeException e) {
                deleteQuietly(snapshot);
                String message = "AI校正用の一時 PDF を作成できませんでした: "
                        + (e.getMessage() == null
                                ? e.getClass().getSimpleName() : e.getMessage());
                session.appendSystem(message);
                session.finish("エラー");
                reportAiError(message);
                return;
            }
        }
        final Path snapshotFile = snapshot;
        // 設定ダイアログで入力された追加の校正指示（改修）
        String userPrompt = AppPreferences.loadAiPrompt();
        aiService.review(agent, pdf, pageCount, userPrompt,
                (standardError, line) -> session.appendOutput(standardError, line))
                .whenComplete((result, error) -> Platform.runLater(() -> {
                    deleteQuietly(snapshotFile);
                    if (requestId != aiRequestSequence) {
                        // 文書切り替え・中止などで古くなった応答は捨てる
                        if (session.isRunning()) {
                            session.finish("中止");
                        }
                        return;
                    }
                    aiWorking.set(false);
                    if (error != null) {
                        String message = aiFailureMessage(error);
                        session.appendSystem(message);
                        session.finish("エラー");
                        reportAiError(message);
                        return;
                    }
                    viewer.setAiReviewResult(result);
                    session.finish(result.isEmpty() ? "完了（指摘なし）"
                            : "完了（" + result.size() + "件の指摘）");
                    statusMessage.set(result.isEmpty()
                            ? "AI校正: 指摘はありませんでした"
                            : "AI校正: " + result.size()
                                    + "件の指摘を表示しています（PDFは変更していません）");
                }));
    }

    /** 実行中の AI 校正を中止し、表示中の結果も消す（改修）。 */
    private void cancelAiProofreading() {
        aiRequestSequence++;
        aiService.cancel();
        aiWorking.set(false);
        viewer.clearAiReviewResult();
        AiTerminalSession session = aiTerminalSession.get();
        if (session != null && session.isRunning()) {
            session.appendSystem("AI校正を中止しました。");
            session.finish("中止");
        }
    }

    private void reportAiError(String message) {
        aiWorking.set(false);
        aiErrorMessage.set(message == null || message.isBlank()
                ? "AI校正に失敗しました。" : message);
    }

    /** 一時ファイルを削除する（失敗は無視・改修）。 */
    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignore) {
            // 削除失敗は無視する（deleteOnExit でも削除される）
        }
    }

    private static String aiFailureMessage(Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return message == null || message.isBlank()
                ? "AI校正に失敗しました。" : message;
    }

    /**
     * 指定の annotation が作業一覧に表示されている（＝このセッションで編集・生成され、
     * 取り消しされていない）か（改修: 赤入れ一覧の太字表示用）。
     */
    public boolean isWorkListItem(PdfAnnotationObject annotation) {
        if (annotation == null) {
            return false;
        }
        for (AnnotationEntry entry : workItems) {
            if (!entry.deleted() && entry.members().contains(annotation)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 全ページの追記項目を赤入れ一覧へ反映する（読込後・コマンド実行後に呼ぶ）。
     *
     * <p>PDF に元からある未対応 annotation（Link・Widget 等）は「追記された項目」
     * ではないため対象外とする。</p>
     */
    public void refreshRedlines() {
        redlines.clear();
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            return;
        }
        for (int i = 0; i < doc.getPageCount(); i++) {
            for (PdfAnnotationObject a : doc.getPage(i).getAnnotations()) {
                if (a instanceof UnsupportedAnnotation) {
                    continue;
                }
                redlines.add(new AnnotationEntry(i, a, entryTypeLabel(a), entrySummary(a)));
            }
        }
    }

    /**
     * ファイルを開いてから現在までに編集した項目を作業一覧へ反映する
     * （読込後・コマンド実行後に呼ぶ。改修）。
     *
     * <p>{@link PdfAnnotationObject#isDirty()} が立った annotation（新規追加・
     * 属性変更・移動など）をセッション内の追跡セットへ記録する。保存で dirty が
     * 解消されても追跡は維持し、ドキュメントから消えたものは一覧から除外する。</p>
     */
    public void refreshWorkItems() {
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            clearWorkTracking();
            workItems.clear();
            return;
        }
        List<PdfAnnotationObject> present = new ArrayList<>();
        for (PdfPage page : doc.getPages()) {
            present.addAll(page.getAnnotations());
        }
        updateEditedAnnotations(editedAnnotations, present);
        // セッション中に生成したオブジェクトを記録する
        for (PdfAnnotationObject a : present) {
            if (a.isDirty() && a.getOriginal().isEmpty()) {
                createdAnnotations.add(a);
            }
        }
        // 削除されたが再び存在するようになったもの（Undo等）は削除一覧から外す
        deletedAnnotations.values().removeIf(e -> isPresent(doc, e.annotation()));

        List<AnnotationEntry> entries = new ArrayList<>();
        // 改修: グループ化された annotation は作業一覧でも1つの行にまとめる
        Set<UUID> emittedGroups = new LinkedHashSet<>();
        for (int i = 0; i < doc.getPageCount(); i++) {
            PdfPage page = doc.getPage(i);
            for (PdfAnnotationObject a : page.getAnnotations()) {
                if (a instanceof UnsupportedAnnotation) {
                    continue;
                }
                UUID groupId = a.getGroupId().orElse(null);
                if (groupId != null) {
                    // グループ化はセッション内の編集操作なので、メンバーが未編集でも
                    // 作業一覧に1行として表示する（改修）
                    if (!emittedGroups.add(groupId)) {
                        continue;
                    }
                    List<PdfAnnotationObject> members = groupMembers(page, groupId);
                    entries.add(new AnnotationEntry(i, a, "グループ",
                            groupSummary(members), false, members));
                    continue;
                }
                if (canceledAnnotations.contains(a) || !isEditedOrCreated(a)) {
                    continue;
                }
                entries.add(new AnnotationEntry(i, a, entryTypeLabel(a),
                        entrySummary(a)));
            }
        }
        // 削除されたオブジェクトも作業一覧に表示する（改修）
        for (DeletedEntry deleted : deletedAnnotations.values()) {
            int pageIndex = doc.getPages().indexOf(deleted.page());
            if (pageIndex < 0
                    || deleted.annotation() instanceof UnsupportedAnnotation) {
                continue;
            }
            UUID groupId = deleted.annotation().getGroupId().orElse(null);
            if (groupId != null) {
                // 存在するグループの行があればそちらに含める（重複させない）
                if (!emittedGroups.add(groupId)) {
                    continue;
                }
                List<PdfAnnotationObject> members = new ArrayList<>();
                for (DeletedEntry member : deletedAnnotations.values()) {
                    if (member.annotation().getGroupId()
                            .filter(groupId::equals).isPresent()) {
                        members.add(member.annotation());
                    }
                }
                entries.add(new AnnotationEntry(pageIndex, deleted.annotation(),
                        "グループ", groupSummary(members), true, members));
            } else {
                entries.add(new AnnotationEntry(pageIndex, deleted.annotation(),
                        entryTypeLabel(deleted.annotation()),
                        entrySummary(deleted.annotation()), true));
            }
        }
        entries.sort(Comparator.comparingInt(AnnotationEntry::pageIndex));
        workItems.setAll(entries);
    }

    /** ページ上の指定グループの構成メンバー（改修）。 */
    private static List<PdfAnnotationObject> groupMembers(PdfPage page, UUID groupId) {
        List<PdfAnnotationObject> members = new ArrayList<>();
        for (PdfAnnotationObject annotation : page.getAnnotations()) {
            if (annotation.getGroupId().filter(groupId::equals).isPresent()) {
                members.add(annotation);
            }
        }
        return members;
    }

    /** グループ行の概要（件数と種別・改修）。 */
    private static String groupSummary(List<PdfAnnotationObject> members) {
        List<String> types = new ArrayList<>();
        for (PdfAnnotationObject annotation : members) {
            String label = entryTypeLabel(annotation);
            if (!types.contains(label)) {
                types.add(label);
            }
        }
        return members.size() + "件（" + String.join("・", types) + "）";
    }

    /**
     * 作業一覧に表示すべき annotation か（改修）。
     *
     * <p>セッション中に生成したものは常に表示する。既存 annotation は作業前
     * スナップショットと状態を比較し、Undo で作業前の状態に戻ったものは除外する。</p>
     */
    private boolean isEditedOrCreated(PdfAnnotationObject annotation) {
        if (createdAnnotations.contains(annotation)) {
            return true;
        }
        // 編集候補（このセッションで一度でも変更された／現在 dirty）でなければ、
        // 状態比較を省略して作業一覧に含めない
        if (!editedAnnotations.contains(annotation) && !annotation.isDirty()) {
            return false;
        }
        PdfAnnotationObject snapshot = originalSnapshots.get(annotation);
        if (snapshot != null) {
            // Undo で作業前の状態に戻ったものは除外する（改修）
            return !annotation.sameState(snapshot);
        }
        return true;
    }

    /** 作業一覧の追跡状態をクリアする（読込・クローズ時・改修）。 */
    private void clearWorkTracking() {
        editedAnnotations.clear();
        originalSnapshots.clear();
        createdAnnotations.clear();
        canceledAnnotations.clear();
        deletedAnnotations.clear();
    }

    /** 現在存在しない annotation か。 */
    private static boolean isPresent(PdfDocument doc, PdfAnnotationObject target) {
        for (PdfPage page : doc.getPages()) {
            if (page.getAnnotations().contains(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * セッション開始時の annotation 状態を複製して保持する（改修）。
     * 読込後とページ追加後に呼び、まだ記録していない annotation を対象にする。
     */
    private void captureMissingSnapshots(PdfDocument doc) {
        for (PdfPage page : doc.getPages()) {
            for (PdfAnnotationObject a : page.getAnnotations()) {
                if (a instanceof UnsupportedAnnotation || originalSnapshots.containsKey(a)
                        || createdAnnotations.contains(a)) {
                    continue;
                }
                if (a.getOriginal().isEmpty()) {
                    createdAnnotations.add(a);
                    continue;
                }
                PdfAnnotationObject snapshot = a.copy();
                if (snapshot != null) {
                    snapshot.setGroupId(a.getGroupId().orElse(null));
                    originalSnapshots.put(a, snapshot);
                }
            }
        }
    }

    /**
     * 作業一覧のアイテムの「取り消し」（改修）。
     *
     * <ul>
     *   <li>削除された項目: 元の位置へ復元する</li>
     *   <li>このセッションで生成された項目: オブジェクトを削除する</li>
     *   <li>既存オブジェクトの編集: 作業前（読込時）の状態へ戻す</li>
     * </ul>
     */
    public void cancelWorkItem(AnnotationEntry entry) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null || entry == null) {
            return;
        }
        annotations.select(null, null);
        // 改修: グループの行は、構成メンバー全体に対して取り消しを行う
        if (entry.isGroup()) {
            if (entry.deleted()) {
                restoreDeletedGroup(entry, doc);
            } else {
                cancelGroupWorkItem(entry);
            }
            return;
        }
        if (entry.deleted()) {
            DeletedEntry deleted = deletedAnnotations.get(entry.annotation());
            PdfPage page = deleted != null ? deleted.page()
                    : pageByIndex(doc, entry.pageIndex());
            if (page == null || !doc.getPages().contains(page)) {
                return;
            }
            int position = deleted == null ? -1 : deleted.position();
            undoManager.execute(CancelWorkCommand.restore(page, entry.annotation(), position));
            return;
        }
        PdfPage page = pageOf(entry.annotation());
        if (page == null) {
            return;
        }
        PdfAnnotationObject target = entry.annotation();
        if (createdAnnotations.contains(target)) {
            // この作業で生成されたオブジェクト → 削除
            undoManager.execute(CancelWorkCommand.delete(page, target));
            return;
        }
        PdfAnnotationObject snapshot = originalSnapshots.get(target);
        if (snapshot != null) {
            // 既存オブジェクト → 作業前の状態へ戻す
            undoManager.execute(CancelWorkCommand.revert(page, target, snapshot));
        }
    }

    /** ページ番号（0始まり）からページを取得する。範囲外は null。 */
    private static PdfPage pageByIndex(PdfDocument doc, int pageIndex) {
        if (pageIndex < 0 || pageIndex >= doc.getPageCount()) {
            return null;
        }
        return doc.getPage(pageIndex);
    }

    /** グループ行の「取り消し」: 生成物は削除、既存物は作業前へ戻す（改修）。 */
    private void cancelGroupWorkItem(AnnotationEntry entry) {
        List<UndoableCommand> commands = new ArrayList<>();
        for (PdfAnnotationObject member : entry.members()) {
            PdfPage page = pageOf(member);
            if (page == null) {
                continue;
            }
            if (createdAnnotations.contains(member)) {
                commands.add(CancelWorkCommand.delete(page, member));
            } else {
                PdfAnnotationObject snapshot = originalSnapshots.get(member);
                if (snapshot != null && !member.sameState(snapshot)) {
                    commands.add(CancelWorkCommand.revert(page, member, snapshot));
                }
            }
        }
        executeCancelCommands(commands);
    }

    /** 削除されたグループ行の「取り消し」: 全メンバーを元の位置へ戻す（改修）。 */
    private void restoreDeletedGroup(AnnotationEntry entry, PdfDocument doc) {
        List<DeletedEntry> deletedMembers = new ArrayList<>();
        for (PdfAnnotationObject member : entry.members()) {
            DeletedEntry deleted = deletedAnnotations.get(member);
            if (deleted != null) {
                deletedMembers.add(deleted);
            }
        }
        // 同じページ内では後ろの位置から戻し、挿入位置のずれを防ぐ
        deletedMembers.sort((a, b) -> {
            int pageA = doc.getPages().indexOf(a.page());
            int pageB = doc.getPages().indexOf(b.page());
            if (pageA != pageB) {
                return Integer.compare(pageA, pageB);
            }
            return Integer.compare(b.position(), a.position());
        });
        List<UndoableCommand> commands = new ArrayList<>();
        for (DeletedEntry deleted : deletedMembers) {
            commands.add(CancelWorkCommand.restore(deleted.page(),
                    deleted.annotation(), deleted.position()));
        }
        executeCancelCommands(commands);
    }

    /** 複数の取り消しコマンドを1 Undo として実行する（改修）。 */
    private void executeCancelCommands(List<UndoableCommand> commands) {
        if (commands.isEmpty()) {
            return;
        }
        undoManager.execute(commands.size() == 1
                ? commands.get(0)
                : new CompositeCommand("取り消し", commands));
    }

    /**
     * セッション内の「編集済み」追跡セットを現在の annotation 集合に合わせて更新する。
     * 消えた annotation を除外し、dirty になった annotation を追加する。
     */
    static void updateEditedAnnotations(Set<PdfAnnotationObject> edited,
            Collection<PdfAnnotationObject> present) {
        Set<PdfAnnotationObject> presentSet = Collections.newSetFromMap(new IdentityHashMap<>());
        presentSet.addAll(present);
        edited.retainAll(presentSet);
        for (PdfAnnotationObject a : present) {
            if (!(a instanceof UnsupportedAnnotation) && a.isDirty()) {
                edited.add(a);
            }
        }
    }

    /** 一覧の選択で対象ページへ移動し、該当 annotation を選択する（改修）。 */
    public void jumpToEntry(AnnotationEntry entry) {
        jumpToEntries(entry == null ? List.of() : List.of(entry), entry);
    }

    /**
     * 一覧で選択された複数の項目へジャンプし、対応する annotation をまとめて
     * 選択する（改修: 赤入れ一覧の複数選択）。
     *
     * @param entries 選択された一覧の行
     * @param anchor  フォーカス行（ページ移動の基準。null なら先頭の行）
     */
    public void jumpToEntries(List<AnnotationEntry> entries, AnnotationEntry anchor) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null || entries == null || entries.isEmpty()) {
            annotations.select(null, null);
            return;
        }
        AnnotationEntry jumpTarget = anchor != null ? anchor : entries.get(0);
        if (jumpTarget.pageIndex() >= 0 && jumpTarget.pageIndex() < doc.getPageCount()) {
            viewer.goToPage(jumpTarget.pageIndex() + 1);
        }
        List<PdfAnnotationObject> targets = new ArrayList<>();
        List<PdfAnnotationObject> anchorTargets = new ArrayList<>();
        PdfPage firstPage = null;
        PdfPage anchorPage = null;
        for (AnnotationEntry entry : entries) {
            if (entry.deleted() || entry.pageIndex() < 0
                    || entry.pageIndex() >= doc.getPageCount()) {
                continue;
            }
            PdfPage page = doc.getPage(entry.pageIndex());
            boolean added = false;
            for (PdfAnnotationObject member : entry.members()) {
                if (page.getAnnotations().contains(member)) {
                    targets.add(member);
                    if (anchor != null && entry == anchor) {
                        anchorTargets.add(member);
                    }
                    added = true;
                }
            }
            if (!added) {
                continue;
            }
            if (firstPage == null) {
                firstPage = page;
            }
            if (anchor != null && entry == anchor) {
                anchorPage = page;
            }
        }
        if (targets.isEmpty()) {
            // 削除済みの行だけが選択された場合はページ移動のみ
            annotations.select(null, null);
            return;
        }
        annotations.selectMultiple(targets, anchorPage != null ? anchorPage : firstPage);
        // 改修: ページが表示されていても対象が画面外なら、ビューをスクロールして
        // 見える状態にする（ズーム100%以下でも対象が可視範囲外なら移動する）
        PdfPage revealPage = anchorPage != null ? anchorPage : firstPage;
        List<PdfAnnotationObject> revealTargets =
                anchorTargets.isEmpty() ? targets : anchorTargets;
        Rectangle2D revealBounds = displayBoundsUnion(revealPage, revealTargets);
        if (revealPage != null && revealBounds != null) {
            viewer.requestReveal(revealPage.getPageIndex(), revealBounds);
        }
    }

    /**
     * 指定ページ上の注釈の表示空間矩形をまとめた外接矩形を返す（改修）。
     * 対象がない場合は null。
     */
    private static Rectangle2D displayBoundsUnion(PdfPage page,
            List<PdfAnnotationObject> annotations) {
        if (page == null) {
            return null;
        }
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        boolean found = false;
        for (PdfAnnotationObject annotation : annotations) {
            if (!page.getAnnotations().contains(annotation)) {
                continue;
            }
            Rectangle2D display =
                    PageCoordinateMapper.rectToDisplay(annotation.getBounds(), page);
            if (display == null) {
                continue;
            }
            minX = Math.min(minX, display.getMinX());
            minY = Math.min(minY, display.getMinY());
            maxX = Math.max(maxX, display.getMaxX());
            maxY = Math.max(maxY, display.getMaxY());
            found = true;
        }
        return found ? new Rectangle2D(minX, minY, maxX - minX, maxY - minY) : null;
    }

    /** 一覧（赤入れ一覧・作業一覧）の種別表示名。プロパティ表示でも共用する。 */
    public static String entryTypeLabel(PdfAnnotationObject a) {
        if (a instanceof CommentAnnotation) {
            return "コメント";
        }
        if (a instanceof TextMemoAnnotation) {
            return "テキスト";
        }
        if (a instanceof HighlightAnnotation) {
            return "ハイライト";
        }
        if (a instanceof StrikeoutAnnotation) {
            return "取消線";
        }
        if (a instanceof InkAnnotation) {
            return "手書き";
        }
        if (a instanceof LineAnnotation line) {
            // トルツメ（取消線）はグループ化された LineAnnotation として保持される
            if (line.getGroupId().isPresent()) {
                return "取消線";
            }
            boolean startEnding = !line.getStartEnding().isNone();
            boolean endEnding = !line.getEndEnding().isNone();
            if (startEnding && endEnding) {
                return "両矢印";
            }
            return startEnding || endEnding ? "矢印" : "直線";
        }
        if (a instanceof SquareAnnotation) {
            return "四角";
        }
        if (a instanceof CircleAnnotation) {
            return "円";
        }
        if (a instanceof ImageAnnotation) {
            return "画像";
        }
        return a.getSubtype();
    }

    /**
     * 選択中の annotation に対応する一覧の行を返す（改修）。
     *
     * @param entries   一覧（赤入れ一覧・作業一覧）
     * @param selection PDF上で選択中の annotation
     * @param current   現在一覧で選択中の行（選択対象に含まれるなら維持する）
     * @return 対応する行。選択が空、または対応する行が無い場合は null
     */
    public static AnnotationEntry findEntryForSelection(List<AnnotationEntry> entries,
            List<PdfAnnotationObject> selection, AnnotationEntry current) {
        if (selection == null || selection.isEmpty()) {
            return null;
        }
        // グループ選択では複数行が該当するため、既に選ばれている行を優先して維持する
        if (current != null && current.members().stream().anyMatch(selection::contains)) {
            return current;
        }
        for (AnnotationEntry entry : entries) {
            if (entry.members().stream().anyMatch(selection::contains)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * 選択中の annotation に対応する一覧の行を全て返す（改修: 複数選択同期）。
     *
     * @param entries   一覧（赤入れ一覧）
     * @param selection PDF上で選択中の annotation
     * @return 対応する行（選択順ではなく一覧の表示順）
     */
    public static List<AnnotationEntry> findEntriesForSelection(
            List<AnnotationEntry> entries, List<PdfAnnotationObject> selection) {
        List<AnnotationEntry> result = new ArrayList<>();
        if (selection == null || selection.isEmpty()) {
            return result;
        }
        for (AnnotationEntry entry : entries) {
            if (entry.members().stream().anyMatch(selection::contains)) {
                result.add(entry);
            }
        }
        return result;
    }

    /** 一覧に表示する補足（本文・行数など。無い場合は空文字列）。 */
    static String entrySummary(PdfAnnotationObject a) {
        if (a instanceof CommentAnnotation comment) {
            return comment.getText().isBlank() ? "（本文なし）" : comment.getText();
        }
        if (a instanceof TextMemoAnnotation memo) {
            return memo.getText().isBlank() ? "（本文なし）" : memo.getText();
        }
        if (a instanceof HighlightAnnotation highlight) {
            return highlight.getQuads().size() + "行";
        }
        if (a instanceof StrikeoutAnnotation strikeout) {
            return strikeout.getQuads().size() + "行";
        }
        if (a instanceof InkAnnotation ink) {
            return ink.getStrokes().size() + "ストローク";
        }
        if (a instanceof ImageAnnotation image && image.getFormat() != null) {
            return image.getFormat().toUpperCase(java.util.Locale.ROOT);
        }
        return "";
    }

    /**
     * 一覧の絞り込みに使う作成者名（改修）。
     *
     * <p>コメントはモデルの作成者、その他の annotation は PDF の /T（Title）を使う。</p>
     */
    public static String entryAuthor(PdfAnnotationObject annotation) {
        if (annotation == null) {
            return "";
        }
        // モデルが保持する作成者名（コメント含む・改修）を優先する
        String author = annotation.getAuthor();
        if (author != null && !author.isBlank()) {
            return author;
        }
        return annotation.getOriginal()
                .map(original -> original.getCOSObject().getString(COSName.T))
                .orElse("");
    }

    /**
     * 一覧に表示するポップアップノート（他ツールが付けた /Contents・改修）。
     * テキストメモ（FreeText）の本文は常時表示されるため対象外とし、
     * コメント（Text）は一覧の本文欄に既に表示されるため対象外とする。
     */
    public static String entryPopupNote(PdfAnnotationObject annotation) {
        if (annotation == null || annotation instanceof TextMemoAnnotation
                || annotation instanceof CommentAnnotation) {
            return "";
        }
        // 改修: ハイライト・取消し線・図形はモデルが保持するポップアップノートを使う
        if (annotation instanceof HighlightAnnotation
                || annotation instanceof StrikeoutAnnotation
                || annotation instanceof com.ppap2.model.ShapeAnnotation) {
            return annotation.getPopupNote().strip();
        }
        return annotation.getOriginal()
                .map(PDAnnotation::getContents)
                .map(String::strip)
                .filter(text -> !text.isEmpty())
                .orElse("");
    }

    public PageRenderCache getRenderCache() {
        return renderCache;
    }

    public ObservableList<Path> getRecentFiles() {
        return recentFiles;
    }

    public ObjectProperty<Path> currentFileProperty() {
        return currentFile;
    }

    public Path getCurrentFile() {
        return currentFile.get();
    }

    public BooleanProperty modifiedProperty() {
        return modified;
    }

    public boolean isModified() {
        return modified.get();
    }

    public BooleanProperty loadingProperty() {
        return loading;
    }

    public StringProperty statusMessageProperty() {
        return statusMessage;
    }

    /** 文字色が青色範囲内のテキストボックスの件数（タイトルバー表示用・改修）。 */
    public IntegerProperty blueTextCountProperty() {
        return blueTextCount;
    }

    public int getBlueTextCount() {
        return blueTextCount.get();
    }

    /** 青色テキストボックスの件数を数え直す（改修）。 */
    public void refreshBlueTextCount() {
        blueTextCount.set(countTextMemosInHueRange(viewer.getDocument(),
                toolPanel.getBlueTextHue1(), toolPanel.getBlueTextHue2()));
    }

    /**
     * 文字色の色相が指定範囲（色相1〜色相2）内のテキストボックスを数える（改修）。
     * 色相1と色相2の小さい方〜大きい方を範囲とする（指定順は不問）。
     * 彩度のない無彩色（黒・白・灰色）は色相を持たないため対象外。
     */
    static int countTextMemosInHueRange(PdfDocument doc, double hue1, double hue2) {
        if (doc == null) {
            return 0;
        }
        int count = 0;
        for (PdfPage page : doc.getPages()) {
            for (PdfAnnotationObject annotation : page.getAnnotations()) {
                if (annotation instanceof TextMemoAnnotation memo
                        && isHueWithinRange(memo.getColor(), hue1, hue2)) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 色の色相が2つの色相の範囲内か（指定順は不問・改修）。 */
    static boolean isHueWithinRange(Color color, double hue1, double hue2) {
        if (color == null || color.getSaturation() < BLUE_HUE_MIN_SATURATION) {
            return false;
        }
        double start = Math.min(hue1, hue2);
        double end = Math.max(hue1, hue2);
        double hue = color.getHue();
        return hue >= start - BLUE_HUE_TOLERANCE && hue <= end + BLUE_HUE_TOLERANCE;
    }

    /** スキャンPDF判定結果（"テキスト情報が存在しません" または空文字列）。 */
    public StringProperty textInfoStatusProperty() {
        return textInfoStatus;
    }

    public TextRectangleExtractor getTextExtractor() {
        return textExtractor;
    }

    /**
     * プライマリビューの表示ページが変わった時に呼ばれる。
     * スキャンPDF（テキスト無し）判定をバックグラウンドで行う。
     */
    public void notifyActivePageChanged(int pageIndex) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null || pageIndex < 0 || pageIndex >= doc.getPageCount()) {
            textInfoStatus.set("");
            return;
        }
        PdfPage page = doc.getPage(pageIndex);
        int token = ++textCheckToken;
        ioExecutor.execute(() -> {
            boolean hasText = textExtractor.hasText(page);
            if (token != textCheckToken) {
                return;
            }
            Platform.runLater(() -> {
                if (token == textCheckToken) {
                    textInfoStatus.set(hasText ? "" : "テキスト情報が存在しません");
                }
            });
        });
    }

    /** PDFをバックグラウンドで読み込む。 */
    public void loadFile(Path path) {
        if (loading.get()) {
            statusMessage.set("読み込み中のため、しばらくお待ちください");
            return;
        }
        // 別の PDF を開くので、実行中の AI 校正と表示中の結果を破棄する（改修）
        cancelAiProofreading();
        // 参照オーバレイは開いていた PDF に紐づくため破棄する（改修）
        clearReferenceOverlay();
        loading.set(true);
        statusMessage.set("読み込み中: " + path.getFileName());
        ioExecutor.execute(() -> {
            try {
                PdfDocument doc = adapter.load(path);
                new PdfAnnotationReader().read(doc);
                Platform.runLater(() -> {
                    PdfDocument old = viewer.getDocument();
                    if (old != null) {
                        renderCache.invalidateDocument(old.getId());
                        try {
                            old.getPdDocument().close();
                        } catch (Exception ignore) {
                            // クローズ失敗は無視
                        }
                    }
                    undoManager.clear();
                    annotations.select(null, null);
                    search.clearAll();
                    // 読み込み中に開始された AI 校正が新しい文書へ適用されないよう、
                    // ここでも要求を無効化する（改修）
                    cancelAiProofreading();
                    // 改修: 設定された起動時の既定ズーム倍率を文書読込時に適用する
                    viewer.setDefaultZoom(AppPreferences.loadDefaultZoom());
                    viewer.setDocument(doc);
                    currentFile.set(path);
                    modified.set(false);
                    // 作業一覧はセッション内の情報なので、新しいファイルを開いたら破棄する。
                    // 作業前状態のスナップショットを取り直す（改修）。
                    clearWorkTracking();
                    captureMissingSnapshots(doc);
                    refreshWorkItems();
                    refreshRedlines();
                    refreshBlueTextCount();
                    AppPreferences.addRecentFile(path);
                    recentFiles.setAll(AppPreferences.loadRecentFiles());
                    statusMessage.set("読み込み完了: " + path.getFileName());
                    loading.set(false);
                });
            } catch (Exception e) {
                AppPreferences.removeRecentFile(path);
                Platform.runLater(() -> {
                    recentFiles.setAll(AppPreferences.loadRecentFiles());
                    statusMessage.set("読み込みに失敗しました: " + path.getFileName());
                    loading.set(false);
                });
            }
        });
    }

    /**
     * 現在開いているPDFを閉じる（アプリ自体は終了しない）。
     * PDDocument を解放し、Undo・選択・検索・作業一覧を初期化する。
     * View は documentProperty の変更 (null) で空状態へ遷移する。
     */
    public void closeDocument() {
        PdfDocument old = viewer.getDocument();
        if (old == null) {
            return;
        }
        // AI校正の実行・表示も文書と一緒に終了する（改修）
        cancelAiProofreading();
        clearReferenceOverlay();
        renderCache.invalidateDocument(old.getId());
        try {
            old.getPdDocument().close();
        } catch (Exception ignore) {
            // クローズ失敗は無視
        }
        undoManager.clear();
        annotations.select(null, null);
        search.clearAll();
        textExtractor.invalidate();
        viewer.setDocument(null);
        currentFile.set(null);
        modified.set(false);
        refreshWorkItems();
        refreshRedlines();
        refreshBlueTextCount();
        statusMessage.set("PDFを閉じました");
    }

    /**
     * 上書き保存。
     *
     * @return 保存できたら true。文書が無い・保存に失敗した場合は false
     */
    public boolean save() {
        Path file = currentFile.get();
        return file != null && saveDocument(file);
    }

    /**
     * 名前を付けて保存。保存に成功したときだけ保存先を現在のファイルにする。
     *
     * @return 保存できたら true
     */
    public boolean saveAs(Path file) {
        if (saveDocument(file)) {
            currentFile.set(file);
            return true;
        }
        return false;
    }

    /** 直近の保存失敗の説明（失敗していなければ空文字列・改修）。 */
    public String getLastSaveError() {
        return lastSaveError;
    }

    /**
     * 保存失敗の原因をユーザー向けの文面にする（改修）。
     * 他のアプリがファイルを開いている場合（Windows の共有違反・アクセス拒否）を
     * 特に案内する。
     */
    static String saveErrorMessage(Path file, Exception error) {
        String name = file == null ? "PDF" : file.getFileName().toString();
        String reason;
        if (error instanceof FileSystemException fsError) {
            // AccessDeniedException も FileSystemException の一種。
            // Windows で他アプリがファイルを開いていると FileSystemException
            // （reason: 別のプロセスが使用中）になる。
            reason = "他のアプリ（Acrobat など）がこのファイルを開いているか、"
                    + "書き込み権限がない可能性があります。"
                    + "ファイルを閉じてから、もう一度保存してください。"
                    + "別の名前で保存することもできます。";
            String osReason = fsError.getReason();
            if (osReason != null && !osReason.isBlank()) {
                reason += "\n（" + osReason + "）";
            }
        } else {
            reason = "保存中にエラーが発生しました。空き容量やファイルの状態を確認してください。"
                    + "別の名前で保存することもできます。";
            String detail = error.getMessage();
            if (detail != null && !detail.isBlank() && !reason.contains(detail)) {
                reason += "\n\n詳細: " + detail;
            }
        }
        return "「" + name + "」を保存できませんでした。\n\n" + reason;
    }

    private boolean saveDocument(Path file) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            lastSaveError = "保存するPDFが開かれていません。";
            return false;
        }
        try {
            // annotation の変更を PDDocument へ反映してから保存する
            doc.getLock().lock();
            try {
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().unlock();
            }
            int repairedFonts = adapter.save(doc, file);
            PdfAnnotationWriter.markAllClean(doc);
            modified.set(false);
            lastSaveError = "";
            // 改修: 旧バージョンが破損させた埋め込みフォントを取り除いた場合はその旨を表示
            statusMessage.set(repairedFonts > 0
                    ? "保存しました（破損した埋め込みフォント " + repairedFonts
                            + " 件を代替フォント表示に変更）: " + file.getFileName()
                    : "保存しました: " + file.getFileName());
            return true;
        } catch (Exception e) {
            // 改修: 終了・閉じる前に保存する場合も含め、原因をエラーダイアログで示す
            lastSaveError = saveErrorMessage(file, e);
            statusMessage.set("保存に失敗しました: " + file.getFileName());
            return false;
        }
    }

    /** annotation・ページ編集コマンドの実行後に呼び出し、未保存状態を示す。 */
    public void markModified() {
        modified.set(true);
    }

    @Override
    public void close() {
        aiRequestSequence++;
        closeReferenceDocument();
        aiService.close();
        ioExecutor.shutdownNow();
        search.close();
        renderCache.close();
        PdfDocument doc = viewer.getDocument();
        if (doc != null) {
            try {
                doc.getPdDocument().close();
            } catch (Exception ignore) {
                // アプリ終了時は無視
            }
        }
    }
}
