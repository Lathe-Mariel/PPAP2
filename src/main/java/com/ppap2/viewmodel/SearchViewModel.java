package com.ppap2.viewmodel;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;
import com.ppap2.service.LinterService;
import com.ppap2.service.SearchService;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * 検索・リンタ検索の ViewModel（仕様3 検索 / 仕様16 リンタ検索）。
 *
 * <p>通常検索（全文検索・前候補・次候補）とリンタ検索（ワード管理は MainViewModel、
 * ハイライト管理は本クラス）を担う。検索はバックグラウンドで実行し、
 * 結果はテキスト選択と同様に画面上のオーバーレイで強調表示する
 * （PDFへは保存しない）。</p>
 */
public final class SearchViewModel implements AutoCloseable {

    private final PdfViewerViewModel viewer;
    private final SearchService searchService;
    private final LinterService linterService;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ppap2-search");
        t.setDaemon(true);
        return t;
    });

    private final StringProperty searchWord = new SimpleStringProperty("");
    private final BooleanProperty caseSensitive = new SimpleBooleanProperty(false);
    private final BooleanProperty widthSensitive = new SimpleBooleanProperty(false);

    private final ObservableList<SearchHit> results = FXCollections.observableArrayList();
    /** 現在フォーカス中の検索結果（次候補/前候補で移動）。 */
    private final ObjectProperty<SearchHit> currentHit = new SimpleObjectProperty<>();
    private final ObservableList<SearchHit> linterHits = FXCollections.observableArrayList();
    /** リンタ検索のON/OFF（改修: ボタンでトグルする）。 */
    private final BooleanProperty linterOn = new SimpleBooleanProperty(false);

    /** 古い検索結果の反映を破棄するためのリクエスト識別子。 */
    private int searchToken;
    private int lintToken;

    public SearchViewModel(PdfViewerViewModel viewer, TextRectangleExtractor extractor) {
        this.viewer = viewer;
        this.searchService = new SearchService(extractor);
        this.linterService = new LinterService(extractor);
    }

    // ----------------------------------------------------------- properties

    public StringProperty searchWordProperty() {
        return searchWord;
    }

    public String getSearchWord() {
        return searchWord.get();
    }

    public void setSearchWord(String word) {
        searchWord.set(word);
    }

    /** 大文字小文字を区別するか（仕様16 オプション）。 */
    public BooleanProperty caseSensitiveProperty() {
        return caseSensitive;
    }

    /** 全角半角を区別するか（仕様16 オプション）。 */
    public BooleanProperty widthSensitiveProperty() {
        return widthSensitive;
    }

    /** 通常検索の結果一覧。 */
    public ObservableList<SearchHit> getResults() {
        return results;
    }

    public ObjectProperty<SearchHit> currentHitProperty() {
        return currentHit;
    }

    public SearchHit getCurrentHit() {
        return currentHit.get();
    }

    /** リンタ検索のハイライト一覧（ワード色は SearchHit.linterWord 参照）。 */
    public ObservableList<SearchHit> getLinterHits() {
        return linterHits;
    }

    /** リンタ検索がONか（改修: ボタンでトグルする）。 */
    public BooleanProperty linterOnProperty() {
        return linterOn;
    }

    public boolean isLinterOn() {
        return linterOn.get();
    }

    // --------------------------------------------------------------- search

    /** 全文検索を実行し、先頭候補へ移動する。 */
    public void search() {
        String word = searchWord.get();
        PdfDocument doc = viewer.getDocument();
        if (doc == null || word == null || word.isBlank()) {
            results.clear();
            currentHit.set(null);
            return;
        }
        int token = ++searchToken;
        boolean cs = caseSensitive.get();
        boolean ws = widthSensitive.get();
        executor.execute(() -> {
            List<SearchHit> found = searchService.search(doc, word.strip(), cs, ws);
            Platform.runLater(() -> {
                if (token != searchToken) {
                    return;
                }
                results.setAll(found);
                moveTo(0);
            });
        });
    }

    /** 次候補へ移動する（末尾の先は先頭へ折り返す）。 */
    public void next() {
        if (results.isEmpty()) {
            return;
        }
        int index = indexOf(currentHit.get());
        moveTo(index < 0 ? 0 : (index + 1) % results.size());
    }

    /** 前候補へ移動する（先頭の前は末尾へ折り返す）。 */
    public void previous() {
        if (results.isEmpty()) {
            return;
        }
        int index = indexOf(currentHit.get());
        moveTo(index <= 0 ? results.size() - 1 : index - 1);
    }

    private int indexOf(SearchHit hit) {
        return hit == null ? -1 : results.indexOf(hit);
    }

    private void moveTo(int index) {
        if (index < 0 || index >= results.size()) {
            currentHit.set(null);
            return;
        }
        SearchHit hit = results.get(index);
        currentHit.set(hit);
        viewer.goToPage(hit.getPageIndex() + 1);
    }

    /** 検索状態をクリアする（文書読込時等）。 */
    public void clearSearch() {
        searchToken++;
        results.clear();
        currentHit.set(null);
    }

    // ---------------------------------------------------------------- lint

    /** リンタ検索を実行する（仕様16: 部分一致・最長一致優先・PDFに保存しない）。 */
    public void lint(List<LinterWord> words) {
        PdfDocument doc = viewer.getDocument();
        if (doc == null) {
            linterHits.clear();
            return;
        }
        linterOn.set(true);
        int token = ++lintToken;
        boolean cs = caseSensitive.get();
        boolean ws = widthSensitive.get();
        executor.execute(() -> {
            List<SearchHit> found = linterService.lint(doc, words, cs, ws);
            Platform.runLater(() -> {
                if (token != lintToken) {
                    return;
                }
                linterHits.setAll(found);
            });
        });
    }

    /** リンタのハイライトを消す。 */
    public void clearLint() {
        lintToken++;
        linterHits.clear();
        linterOn.set(false);
    }

    /** 検索・リンタの状態を全て消す（文書読込時）。 */
    public void clearAll() {
        clearSearch();
        clearLint();
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
