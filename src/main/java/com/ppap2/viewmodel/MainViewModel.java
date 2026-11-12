package com.ppap2.viewmodel;

import java.nio.file.Path;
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
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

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

    /** コメント一覧の1行分。 */
    public record CommentEntry(int pageIndex, CommentAnnotation comment) {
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
    private final CorrectionViewModel corrections =
            new CorrectionViewModel(undoManager, this::markModified);
    private final PageEditorViewModel pageEditor = new PageEditorViewModel(undoManager, viewer);
    private final SearchViewModel search = new SearchViewModel(viewer, textExtractor);
    private final ObservableList<CommentEntry> comments = FXCollections.observableArrayList();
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
        // コマンド実行（Undo/Redo 含む）後にコメント一覧・校正指示一覧を更新する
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

    /** 校正指示の生成とセッション内一覧（仕様17〜19）。 */
    public CorrectionViewModel getCorrections() {
        return corrections;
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
            if (linterWords.get(i).getWord().equals(word)) {
                // LinterWord は不変なので同位置に置き換える
                linterWords.set(i, new LinterWord(word, color));
                break;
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
        refreshComments();
        corrections.refresh(viewer.getDocument());
    }

    /** コメント一覧（ページ番号付き、作成順）。 */
    public ObservableList<CommentEntry> getComments() {
        return comments;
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

    /** ページ毎のコメントを一覧へ反映する（読込後・コマンド実行後に呼ぶ）。 */
    public void refreshComments() {
        comments.clear();
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            return;
        }
        for (int i = 0; i < doc.getPageCount(); i++) {
            for (PdfAnnotationObject a : doc.getPage(i).getAnnotations()) {
                if (a instanceof CommentAnnotation comment) {
                    comments.add(new CommentEntry(i, comment));
                }
            }
        }
    }

    /** コメント一覧の選択で対象ページへ移動し、該当コメントを選択する（仕様12 ジャンプ）。 */
    public void jumpToComment(CommentEntry entry) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null || entry == null
                || entry.pageIndex() < 0 || entry.pageIndex() >= doc.getPageCount()) {
            return;
        }
        viewer.goToPage(entry.pageIndex() + 1);
        annotations.select(entry.comment(), doc.getPage(entry.pageIndex()));
    }

    /** 校正指示一覧の選択で対象ページへ移動し、グループ全体を選択する。 */
    public void jumpToCorrection(CorrectionViewModel.CorrectionEntry entry) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null || entry == null
                || entry.pageIndex() < 0 || entry.pageIndex() >= doc.getPageCount()) {
            return;
        }
        viewer.goToPage(entry.pageIndex() + 1);
        PdfPage page = doc.getPage(entry.pageIndex());
        for (PdfAnnotationObject member : entry.members()) {
            if (page.getAnnotations().contains(member)) {
                annotations.select(member, page);
                return;
            }
        }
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
                    corrections.clear();
                    search.clearAll();
                    viewer.setDocument(doc);
                    currentFile.set(path);
                    modified.set(false);
                    refreshComments();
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
     * PDDocument を解放し、Undo・選択・校正指示・検索・コメント一覧を初期化する。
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
        corrections.clear();
        search.clearAll();
        textExtractor.invalidate();
        viewer.setDocument(null);
        currentFile.set(null);
        modified.set(false);
        refreshComments();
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
