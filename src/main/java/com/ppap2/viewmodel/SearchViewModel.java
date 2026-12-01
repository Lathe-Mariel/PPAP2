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

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;
import com.ppap2.service.LinterService;
import com.ppap2.service.SearchService;
import com.ppap2.service.SpecialLintService;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.paint.Color;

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
    private final SpecialLintService specialLintService;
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
    /**
     * 検索対象リストのクリックで指定されたヒット（改修）。
     * 通常検索・特殊リンタの両方からビューワへ「ここへジャンプ」を伝える。
     */
    private final ObjectProperty<SearchHit> focusedHit = new SimpleObjectProperty<>();
    private final ObservableList<SearchHit> linterHits = FXCollections.observableArrayList();
    /** リンタ検索のON/OFF（改修: ボタンでトグルする）。 */
    private final BooleanProperty linterOn = new SimpleBooleanProperty(false);

    // ---- 特殊リンタ（改修: 検索パネル「特殊」タブ） ----
    private final ObservableList<SearchHit> courierHits = FXCollections.observableArrayList();
    private final ObservableList<SearchHit> superscriptHits = FXCollections.observableArrayList();
    /** 図写真表リスト（「図N」「表N」「写真N」「リストN」1〜2桁）のヒット一覧（改修）。 */
    private final ObservableList<SearchHit> figureTableHits =
            FXCollections.observableArrayList();
    private final BooleanProperty courierLintOn = new SimpleBooleanProperty(false);
    private final BooleanProperty superscriptLintOn = new SimpleBooleanProperty(false);
    private final BooleanProperty figureTableLintOn = new SimpleBooleanProperty(false);
    /** 特殊オプションのハイライト色（設定可能・改修）。 */
    private final ObjectProperty<Color> courierColor =
            new SimpleObjectProperty<>(SpecialLintService.COURIER_COLOR);
    private final ObjectProperty<Color> superscriptColor =
            new SimpleObjectProperty<>(SpecialLintService.SUPERSCRIPT_COLOR);
    private final ObjectProperty<Color> figureTableColor =
            new SimpleObjectProperty<>(SpecialLintService.FIGURE_TABLE_COLOR);
    /** 特殊リンタのヒットを拡大表示するか（改修: 特殊タブの拡大ボタン）。 */
    private final BooleanProperty specialHighlightEnlarged = new SimpleBooleanProperty(false);
    /** 特殊タブの検索対象リストで選択中のヒット（オーバーレイ色の変更用・改修）。 */
    private final ObjectProperty<SearchHit> selectedSpecialHit = new SimpleObjectProperty<>();

    /** 古い検索結果の反映を破棄するためのリクエスト識別子。 */
    private int searchToken;
    private int lintToken;
    private int courierToken;
    private int superscriptToken;
    private int figureTableToken;

    public SearchViewModel(PdfViewerViewModel viewer, TextRectangleExtractor extractor) {
        this.viewer = viewer;
        this.searchService = new SearchService(extractor);
        this.linterService = new LinterService(extractor);
        this.specialLintService = new SpecialLintService(extractor);
        // 色変更を既存ヒットへ即時反映する（リスト・オーバーレイの再描画はView側）
        courierColor.addListener((o, ov, nv) -> applyColor(courierHits, nv));
        superscriptColor.addListener((o, ov, nv) -> applyColor(superscriptHits, nv));
        figureTableColor.addListener((o, ov, nv) -> applyColor(figureTableHits, nv));
    }

    private static void applyColor(List<SearchHit> hits, Color color) {
        if (color == null) {
            return;
        }
        for (SearchHit hit : hits) {
            hit.setHighlightColor(color);
        }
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

    /** 検索対象リストのクリックで指定されたヒット（改修）。 */
    public ObjectProperty<SearchHit> focusedHitProperty() {
        return focusedHit;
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

    /** クーリエ（Courier フォント）リンタのヒット一覧。 */
    public ObservableList<SearchHit> getCourierHits() {
        return courierHits;
    }

    /** クーリエリンタがONか。 */
    public BooleanProperty courierLintOnProperty() {
        return courierLintOn;
    }

    public boolean isCourierLintOn() {
        return courierLintOn.get();
    }

    /** 上付き文字リンタのヒット一覧。 */
    public ObservableList<SearchHit> getSuperscriptHits() {
        return superscriptHits;
    }

    /** 上付きリンタがONか。 */
    public BooleanProperty superscriptLintOnProperty() {
        return superscriptLintOn;
    }

    public boolean isSuperscriptLintOn() {
        return superscriptLintOn.get();
    }

    /** クーリエのハイライト色（設定可能・改修）。 */
    public ObjectProperty<Color> courierColorProperty() {
        return courierColor;
    }

    /** 上付きのハイライト色（設定可能・改修）。 */
    public ObjectProperty<Color> superscriptColorProperty() {
        return superscriptColor;
    }

    /** 図写真表リストのハイライト色（設定可能・改修）。 */
    public ObjectProperty<Color> figureTableColorProperty() {
        return figureTableColor;
    }

    /** 図写真表リストのヒット一覧。 */
    public ObservableList<SearchHit> getFigureTableHits() {
        return figureTableHits;
    }

    /** 図写真表リストの検索がONか。 */
    public BooleanProperty figureTableLintOnProperty() {
        return figureTableLintOn;
    }

    public boolean isFigureTableLintOn() {
        return figureTableLintOn.get();
    }

    /** 特殊リンタのヒットを拡大表示するか（改修）。 */
    public BooleanProperty specialHighlightEnlargedProperty() {
        return specialHighlightEnlarged;
    }

    public boolean isSpecialHighlightEnlarged() {
        return specialHighlightEnlarged.get();
    }

    /** 特殊タブの検索対象リストで選択中のヒット。 */
    public ObjectProperty<SearchHit> selectedSpecialHitProperty() {
        return selectedSpecialHit;
    }

    public SearchHit getSelectedSpecialHit() {
        return selectedSpecialHit.get();
    }

    /** 特殊タブの検索対象リストの選択を解除する。 */
    public void clearSelectedSpecialHit() {
        selectedSpecialHit.set(null);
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

    /**
     * 検索対象リストのクリック: 該当候補へ移動する（改修）。
     * 現在候補の強調表示と、ビューワのスクロールを行う。
     */
    public void selectResult(SearchHit hit) {
        if (hit == null) {
            return;
        }
        currentHit.set(hit);
        focusHit(hit);
    }

    /** 特殊リンタの検索対象リストの選択: 該当箇所へジャンプする（改修）。 */
    public void focusSpecialHit(SearchHit hit) {
        selectedSpecialHit.set(hit);
        focusHit(hit);
    }

    /** 対象ページへ移動し、ビューワへ「ここへジャンプ」を通知する。 */
    private void focusHit(SearchHit hit) {
        if (hit == null) {
            return;
        }
        viewer.goToPage(hit.getPageIndex() + 1);
        // 同じヒットを再クリックしても再スクロールできるよう一度クリアする
        focusedHit.set(null);
        focusedHit.set(hit);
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

    // ------------------------------------------------------- special lint

    /** クーリエ（Courier フォント）のハイライトを実行する（改修）。 */
    public void lintCourier() {
        PdfDocument doc = viewer.getDocument();
        courierLintOn.set(true);
        if (doc == null) {
            courierHits.clear();
            return;
        }
        int token = ++courierToken;
        executor.execute(() -> {
            List<SearchHit> found = specialLintService.lintCourier(doc, courierColor.get());
            Platform.runLater(() -> {
                if (token != courierToken) {
                    return;
                }
                courierHits.setAll(found);
                clearSelectedSpecialIfMissing();
            });
        });
    }

    /** クーリエのハイライトを消す（改修）。 */
    public void clearCourierLint() {
        courierToken++;
        courierHits.clear();
        courierLintOn.set(false);
        clearSelectedSpecialIfMissing();
    }

    /** 上付き文字のハイライトを実行する（改修）。 */
    public void lintSuperscript() {
        PdfDocument doc = viewer.getDocument();
        superscriptLintOn.set(true);
        if (doc == null) {
            superscriptHits.clear();
            return;
        }
        int token = ++superscriptToken;
        executor.execute(() -> {
            List<SearchHit> found = specialLintService.lintSuperscript(doc, superscriptColor.get());
            Platform.runLater(() -> {
                if (token != superscriptToken) {
                    return;
                }
                superscriptHits.setAll(found);
                clearSelectedSpecialIfMissing();
            });
        });
    }

    /** 上付き文字のハイライトを消す（改修）。 */
    public void clearSuperscriptLint() {
        superscriptToken++;
        superscriptHits.clear();
        superscriptLintOn.set(false);
        clearSelectedSpecialIfMissing();
    }

    /** 図写真表リストの検索を実行する（改修）。 */
    public void lintFigureTable() {
        PdfDocument doc = viewer.getDocument();
        figureTableLintOn.set(true);
        if (doc == null) {
            figureTableHits.clear();
            return;
        }
        int token = ++figureTableToken;
        executor.execute(() -> {
            List<SearchHit> found = specialLintService.lintFigureTable(doc, figureTableColor.get());
            Platform.runLater(() -> {
                if (token != figureTableToken) {
                    return;
                }
                figureTableHits.setAll(found);
                clearSelectedSpecialIfMissing();
            });
        });
    }

    /** 図写真表リストのハイライトを消す（改修）。 */
    public void clearFigureTableLint() {
        figureTableToken++;
        figureTableHits.clear();
        figureTableLintOn.set(false);
        clearSelectedSpecialIfMissing();
    }

    /** 選択中の特殊ヒットが一覧から消えていたら選択を解除する。 */
    private void clearSelectedSpecialIfMissing() {
        SearchHit selected = selectedSpecialHit.get();
        if (selected != null && !courierHits.contains(selected)
                && !superscriptHits.contains(selected)
                && !figureTableHits.contains(selected)) {
            selectedSpecialHit.set(null);
        }
    }

    /** 検索・リンタの状態を全て消す（文書読込時）。 */
    public void clearAll() {
        clearSearch();
        clearLint();
        clearCourierLint();
        clearSuperscriptLint();
        clearFigureTableLint();
        clearSelectedSpecialHit();
        focusedHit.set(null);
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
