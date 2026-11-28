package com.ppap2.viewmodel;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.adapter.PageRenderCache;
import com.ppap2.adapter.PdfAnnotationReader;
import com.ppap2.adapter.PdfAnnotationWriter;
import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.command.PageEditCommand;
import com.ppap2.command.UndoManager;
import com.ppap2.command.UndoableCommand;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;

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
            String typeLabel, String summary) {
    }

    private final PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
    private final PageRenderCache renderCache = new PageRenderCache(adapter);
    private final TextRectangleExtractor textExtractor = new TextRectangleExtractor();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ppap2-io");
        t.setDaemon(true);
        return t;
    });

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
    /** リンタワード一覧（仕様16: 最大20件。永続化せずセッション内のみで管理）。 */
    private final ObservableList<LinterWord> linterWords = FXCollections.observableArrayList();
    private static final int MAX_LINTER_WORDS = 20;
    private final ObservableList<Path> recentFiles =
            FXCollections.observableArrayList(AppPreferences.loadRecentFiles());
    private final ObjectProperty<Path> currentFile = new SimpleObjectProperty<>();
    private final BooleanProperty modified = new SimpleBooleanProperty(false);
    private final BooleanProperty loading = new SimpleBooleanProperty(false);
    private final StringProperty statusMessage = new SimpleStringProperty("PDFを開いてください（ドラッグ＆ドロップ可）");
    private final StringProperty textInfoStatus = new SimpleStringProperty("");
    /** ページ構造の変更回数（挿入・削除・回転・複製・並べ替え・結合・分割で増加）。 */
    private final IntegerProperty structureVersion = new SimpleIntegerProperty(0);
    /** テキスト状態チェックの最新リクエスト識別子。 */
    private int textCheckToken;

    public MainViewModel() {
        // コマンド実行（Undo/Redo 含む）後に赤入れ一覧・作業一覧を更新する
        undoManager.setAfterCommandListener(this::refreshAfterCommand);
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
        if (command instanceof PageEditCommand) {
            // ページ構造が変わった操作: ページ数・表示・サムネイル・各種キャッシュを更新
            PdfDocument doc = viewer.getDocument();
            annotations.select(null, null);
            viewer.refreshPageCount();
            textExtractor.invalidate();
            if (doc != null) {
                renderCache.invalidateDocument(doc.getId());
            }
            search.clearAll();
            structureVersion.set(structureVersion.get() + 1);
        }
        refreshWorkItems();
        refreshRedlines();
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

    /**
     * 作業一覧（ファイルを開いてから編集した項目、ページ順）。
     * セッション内のみで管理し、永続化しない。
     */
    public ObservableList<AnnotationEntry> getWorkItems() {
        return workItems;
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
            editedAnnotations.clear();
            workItems.clear();
            return;
        }
        List<PdfAnnotationObject> present = new ArrayList<>();
        for (PdfPage page : doc.getPages()) {
            present.addAll(page.getAnnotations());
        }
        updateEditedAnnotations(editedAnnotations, present);

        workItems.clear();
        for (int i = 0; i < doc.getPageCount(); i++) {
            for (PdfAnnotationObject a : doc.getPage(i).getAnnotations()) {
                if (editedAnnotations.contains(a) && !(a instanceof UnsupportedAnnotation)) {
                    workItems.add(new AnnotationEntry(i, a, entryTypeLabel(a), entrySummary(a)));
                }
            }
        }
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
        PdfDocument doc = viewer.getDocument();
        if (doc == null || entry == null
                || entry.pageIndex() < 0 || entry.pageIndex() >= doc.getPageCount()) {
            return;
        }
        viewer.goToPage(entry.pageIndex() + 1);
        annotations.select(entry.annotation(), doc.getPage(entry.pageIndex()));
    }

    /** 一覧（赤入れ一覧・作業一覧）の種別表示名。 */
    static String entryTypeLabel(PdfAnnotationObject a) {
        if (a instanceof CommentAnnotation) {
            return "コメント";
        }
        if (a instanceof TextMemoAnnotation) {
            return "テキスト";
        }
        if (a instanceof HighlightAnnotation) {
            return "ハイライト";
        }
        if (a instanceof InkAnnotation) {
            return "手書き";
        }
        if (a instanceof LineAnnotation line) {
            // トルツメ（取消線）はグループ化された LineAnnotation として保持される
            if (line.getGroupId().isPresent()) {
                return "取消線";
            }
            return switch (line.getArrowStyle()) {
                case END_ARROW, START_ARROW -> "矢印";
                case BOTH_ARROW -> "両矢印";
                case NONE -> "直線";
            };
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
        if (current != null && selection.contains(current.annotation())) {
            return current;
        }
        for (AnnotationEntry entry : entries) {
            if (selection.contains(entry.annotation())) {
                return entry;
            }
        }
        return null;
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
        if (a instanceof InkAnnotation ink) {
            return ink.getStrokes().size() + "ストローク";
        }
        if (a instanceof ImageAnnotation image && image.getFormat() != null) {
            return image.getFormat().toUpperCase(java.util.Locale.ROOT);
        }
        return "";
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
                    viewer.setDocument(doc);
                    currentFile.set(path);
                    modified.set(false);
                    // 作業一覧はセッション内の情報なので、新しいファイルを開いたら破棄する
                    editedAnnotations.clear();
                    refreshWorkItems();
                    refreshRedlines();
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
        statusMessage.set("PDFを閉じました");
    }

    /** 上書き保存。 */
    public void save() {
        Path file = currentFile.get();
        if (file != null) {
            saveDocument(file);
        }
    }

    /** 名前を付けて保存。 */
    public void saveAs(Path file) {
        saveDocument(file);
        currentFile.set(file);
    }

    private void saveDocument(Path file) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            return;
        }
        try {
            // annotation の変更を PDDocument へ反映してから保存する
            doc.getLock().writeLock().lock();
            try {
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            adapter.save(doc, file);
            PdfAnnotationWriter.markAllClean(doc);
            modified.set(false);
            statusMessage.set("保存しました: " + file.getFileName());
        } catch (Exception e) {
            statusMessage.set("保存に失敗しました: " + file.getFileName());
        }
    }

    /** annotation・ページ編集コマンドの実行後に呼び出し、未保存状態を示す。 */
    public void markModified() {
        modified.set(true);
    }

    @Override
    public void close() {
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
