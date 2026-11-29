# PPAP2 開発引き継ぎドキュメント

最終更新: 2026-11-09

## 1. プロジェクト概要

**PPAP2 — PDF校正・レビューシステム**。雑誌編集者・筆者向け、紙ゲラ赤字校正の電子化デスクトップアプリ。

| 項目 | 内容 |
| --- | --- |
| 技術スタック | Java 21 LTS + JavaFX 21.0.13 + Apache PDFBox 3.0.7 (Windows 11、液晶タブレット対応) |
| アーキテクチャ | MVVM + Command Pattern + UndoManager (View → ViewModel → UndoManager → Command → Model) |
| 仕様 | `specification/要求仕様.md` (25領域・823行) / `specification/UML.md` / `specification/MVVM設計.md` |

## 2. 現在の状態

- **計画フェーズ0〜7 すべて完了**。仕様25領域すべて実装済み。
- 自動テスト **119件すべて合格** (`./mvnw verify` = BUILD SUCCESS)
- スモークテスト (`timeout 40 ./mvnw javafx:run`、exit 143 はタイムアウトkillによる正常) エラーなし
- 2026-11-09: ユーザー指摘のズーム不具合4件を修正済み
  1. `PageLayoutEngine.setZoom` が実体化済みページの画像・annotationオーバーレイを更新していなかった → `updateSize(zoom)` + 再ラスタ依頼を追加
  2. Ctrl+ホイールの方向が逆だった → 上回転=拡大へ修正
  3. マウス位置中心のズーム補正が無効だった（pickedノード相対座標の誤用 + レイアウト前の古い寸法で計算）→ シーン座標 + 二重runLaterでレイアウト確定後に補正
  4. ピンチズームに中心補正がなかった → ZOOM_STARTED でアンカー記録、ZOOM で冪等補正
- 2026-11-28: 「次ページ」で最終ページへ移動してもページ番号が最終ページ-1のままになる問題を修正。ScrollPane の外寸ではなく `getViewportBounds()` で可視領域を計算し、最下部スクロール時は最終ページを現在ページとして追跡する
- 2026-11-28: コメントアイコンの右クリックでコメント編集カードが開かないよう修正（左クリック時のみ開く）。右クリックはコンテキストメニューのみ
- 2026-11-29: 赤入れ一覧パネルを追加（改修）。PDFに追記した全項目を種別・ページ番号・本文/行数付きで一覧表示し、選択で対象ページへジャンプ・annotation選択する。`MainViewModel.refreshRedlines` がコマンド実行・読込・閉じるたびに一覧を再構築する（未対応annotationは対象外）。メニュー「表示」−「赤入れ一覧表示」で切替、**デフォルト非表示**。テストは `RedlineEntryTest`（11件）
- 2026-11-29: 赤入れ一覧とPDF側の選択を連動。`AnnotationViewModel.getSelection()` の変化で一覧の該当行を選択（ハイライト）し、一覧再構築後は `Platform.runLater` で選択を復元する。プログラム選択時は `syncing` フラグでジャンプの再入を抑止
- 2026-11-29: ハイライトのコンテキストメニューから「複製」を削除（改修）。単体・複数選択（投げ縄）とも、選択にハイライトが含まれる場合は「複製」を表示しない
- 2026-11-29: リンタワードの色設定を変更。リストボックス下の ColorPicker を廃止し、一覧アイテムのダブルクリックで ColorPicker のパレットを直接表示する（ダイアログは挟まない）。色見本の位置に透明・マウス透過の ColorPicker を重ね、`show()` のアンカーにする。値変更時にワード色を更新してリンタON中は再検索する。チェックボックス上のダブルクリックは ON/OFF 操作を優先して除外
- 2026-11-29: リンタ検索対象リストを改修。各ワードにON/OFFチェックボックスを追加し、チェックボックスの左横に目のアイコン（SVGPath＋Circleで描画）を表示する。`LinterWord.enabled` を追加し、`LinterService.lint` はOFFのワードを対象外にする。リンタON中にON/OFFを切り替えると即座に再検索し、OFFの行はアイコン・色見本・ラベルを薄く表示する
- 2026-11-29: 「テキスト」ボタン右クリックでテキスト設定ダイアログを表示（改修）。フォント（ゴシック/明朝）・フォントサイズ・行間を設定し、新規テキストメモの既定値として使う。`AppPreferences.saveMemoSettings` で永続化。行間は `TextMemoAnnotation.lineSpacing`（行の高さ＝フォントサイズ×倍率・既定1.25）としてモデルに追加し、PDFカスタムキー `/PPAP2Line` で保存、`AppearanceStreamGenerator`（lineH）と `TextMemoNode`（JavaFX Text.lineSpacing）で反映する
- 2026-11-29: 設定ダイアログに編集者名のテキストボックスを追加（改修）。`AppPreferences.loadAuthorName/saveAuthorName` で永続化し、`ToolPanelViewModel` のコメント作成者へ反映する。空欄は既定名「編集者」に正規化。設定は OK 時のみ保存
- 2026-11-29: 「選択」ツールの長押しを右クリック相当にした（改修）。annotation を約0.8秒押し続けて離すと右クリックと同じ編集メニューを表示する。`AnnotationOverlayController.beginSelectHold/markSelectHoldMoved/finishSelectHold` で判定し、5pxを超えて移動した場合は移動操作として扱いメニューを出さない。表示位置は Press 時の画面座標
- 2026-11-29: 赤入れ一覧のアイテムをクリックしたときに、一覧がスクロールしないよう修正。一覧クリック起点のジャンプ中は `suppressScroll` フラグで `scrollTo` を抑止する（PDF側の選択による該当行へのスクロールは維持）
- 2026-11-29: コメント一覧パネルを削除し、代わりに「作業一覧」パネルを追加（改修）。ファイルを開いてから編集した項目をセッション内だけで一覧表示する（永続化しない）。`MainViewModel.refreshWorkItems` が `isDirty` の立った annotation を `editedAnnotations`（LinkedHashSet）へ記録し、保存で clean になっても追跡を維持、ドキュメントから消えたものは除外する。赤入れ一覧と表示部品 `AnnotationListView` を共用し、選択ジャンプ・選択ハイライトも共通。メニュー「表示」−「作業一覧表示」で切替、**デフォルト表示**。`CommentListView` は削除
- 2026-11-29: 「コメント」ツールの挙動を改修。コメント生成直後は選択状態になり、コメントアイコンをドラッグすると位置を移動できる（従来は新規コメントが生成されていた）。選択中に何もない場所をクリックすると、新規生成せず選択解除のみを行う。解除後のクリックで新規コメントを生成できる。`AnnotationOverlayController.pressed` のコメント分岐（選択＋ドラッグ開始）と `handlePagePressed` の `COMMENT` 分岐（`deselectSelectedComment`）で判定
- 2026-11-29: Text Select の2段組対応（改修）。従来は「直前の文字と同じ高さなら同一行」で行を作っていたため、左右の段が同じ高さに並ぶ2段組PDFでは行がページ幅いっぱいに連結され、片方の段の複数行選択が他方の段を巻き込んでいた。新規 `service/TextLineLayout` で、行の高さの重なりで行の帯を作り、行カバレッジ（各Xを覆う行数）の谷から縦の段間を検出し、段ごとに行を分割して読み順（左段→右段）に並べる。`MarkerHighlightService.selectGlyphs`（ドラッグ選択・マーカーハイライト）と `TextSelectionViewModel`（単語・行選択）が共用。段をまたぐ見出し行は分割しない。単段組・短い段・段をまたぐ見出しをテスト（`TextLineLayoutTest` 6件、`TextSelectionColumnTest` 5件）
- 2026-11-29: 「テキスト」ツールで作ったテキストメモが Acrobat Reader で正しく表示されない問題を修正（改修）。`AppearanceStreamGenerator.generateFreeText` が本文を改行文字だけで行分割していたため、長い本文が枠幅を超える1行のまま描かれ、appearance の BBox で切り落とされて Acrobat では先頭付近しか見えなかった。画面上の `TextMemoNode`（`Text.setWrappingWidth`）と同じく注釈の幅（回転90/270度は高さ）で折り返す `wrapText` を追加し、日本語は文字単位・欧文は空白区切りの語単位で折り返す。CR/CRLF も改行として扱う。参照 `user_test/App1_original.pdf` の Acrobat 製テキストボックスと同じく、折り返した行を枠の左上から行間（`fontSize×lineSpacing`）で描画する。回帰テストは `TextMemoOutlineAppearanceTest.longTextIsWrappedInsideAppearanceWidth` / `carriageReturnStartsNewLine`
- 2026-11-29: 保存PDFを Acrobat で開くと「埋め込みフォント『CJCPTO+ITCAvantGardeStd-Bk』を抽出できません」と警告される問題を修正（改修）。原因は、旧バージョンが同一パスへ直接 `PDDocument.save` してフォントストリームを破壊したファイル（`user_test/App1_ppap_save.pdf` の `/T1_0` は復号不能なバイト列）で、現行の一時ファイル経由の保存では再現しない。`PdfBoxDocumentAdapter.save` で、ページ／フォームXObject／annotation appearance／AcroForm DR のフォントディスクリプタを検査し、復号できない埋め込みプログラム（`/FontFile`・`/FontFile2`・`/FontFile3`）を取り除いてから保存するようにした（ビューアの代替フォントで表示、警告なし）。保存時の修復件数をステータスバーに表示する。回帰テストは `OverwriteSaveTest.saveRemovesBrokenEmbeddedFont` / `saveKeepsValidEmbeddedFont`（正常フォントはバイト一致で保持）
- 2026-11-29: 未保存の変更がある状態でアプリ／PDFを閉じようとしたときの確認ダイアログを追加（改修）。`MainView.confirmCloseOrSave(action)` が「保存して終了/閉じる/開く・保存せずに…・キャンセル」を提示し、保存失敗時は操作を中止する。適用箇所はウィンドウの×（`stage.setOnCloseRequest`）、メニュー「終了」「PDFを閉じる」（Ctrl+W）、「開く」（ファイル選択・最近開いたファイル・ドラッグ＆ドロップ）。`MainViewModel.save()` は成否を返す `boolean` に変更（保存失敗時は閉じない）。あわせて、ページ編集コマンド（挿入・削除・回転・複製・移動・分割・結合）でも `markModified()` を呼び、タイトルの `*` と確認対象に含めるようにした
- 2026-11-29: 上書き保存に失敗したとき（他のアプリがPDFを開いている等）のエラーダイアログを追加（改修）。`MainViewModel.save()/saveAs()` は失敗理由を `getLastSaveError()` に保持し、`MainView.showSaveErrorAlert` が `AlertType.ERROR` で表示する。`AccessDeniedException`・`FileSystemException` は「他のアプリが開いている可能性／ファイルを閉じて再試行／別名で保存」を案内し、OSの理由（共有違反等）も併記する。保存失敗時は元ファイルを置換しない（一時ファイル保存のため原ファイルは無傷）ので、閉じる前の保存に失敗した場合は操作を中止する。回帰テストは `MainViewModelSaveErrorTest`
- **残作業**: `docs/manual-test.md` の手動確認の実施（特に ペンタブ実機、保存PDFをAcrobat/Chromeで開く確認）

## 3. 新PCでの環境構築

### 3.1 JDK 21

Adoptium API から Temurin JDK 21 (Windows x64 zip) をダウンロード・展開:

```
https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse
```

`C:\tools\jdk-21` へ展開推奒（任意の場所で可）。`JAVA_HOME` を設定するだけでよく、システムPATHへの登録は不要。

### 3.2 その他

- **Maven 不要** — リポジトリに mvnw / mvnw.cmd / .mvn/ 同梱（ラッパーがMavenを自動ダウンロード）
- Git 2.x（clone用）
- アプリ起動にJavaFX SDKの別途インストール不要（Maven依存で解決）

## 4. ビルド・実行・テスト

```bash
# コマンドプロンプト
set JAVA_HOME=C:\tools\jdk-21
mvnw.cmd verify          # コンパイル + JUnit 119件
mvnw.cmd javafx:run      # アプリ起動 (com.ppap2.view.App)

# Git Bash
export JAVA_HOME=/c/tools/jdk-21
./mvnw verify && ./mvnw javafx:run
```

- `javac` のエラーメッセージは MS932 文字化けするが実害なし
- 手動テスト手順書: `docs/manual-test.md`（25領域の全項目）
- テスト用PDF生成: `src/test/java/com/ppap2/testutil/TestPdfGenerator.java`

## 5. ソース構成 (107ファイル / 約15,400行 + テスト19ファイル)

```
src/main/java/com/ppap2/
  model/      真実の源となるメモリモデル。PdfDocument, PdfPage,
              PdfAnnotationObject(abstract), Text/FreeText/Highlight/Ink/Line/
              Square/Circle/Image/Unsupported Annotation, InkStroke, InkPoint,
              AnnotationGroup, PdfSelection,
              LinterWord, SearchHit ほか
  adapter/    PdfBoxDocumentAdapter(load/render/save), PdfAnnotationReader/Writer,
              AppearanceStreamGenerator(保存時appearance自前生成),
              TextRectangleExtractor(PDFTextStripper継承・文字矩形抽出),
              UnsupportedAppearanceRenderer(未対応annotation表示), MemoFontResolver,
              PageRenderCache(ラスタキャッシュ・0.25刻みスケール), AppPreferences
  command/    UndoableCommand(if), UndoManager(100件上限), annotation系
              (Add/Move/Delete/PropertyChange等), ページ系
              (InsertPage/DeletePages/RotatePages/DuplicatePages/MovePages/
              InsertPdf/MergePdf/SplitPdf), CompositeCommand
  service/    SearchService, LinterService(最長一致), TextNormalizer,
              AnnotationHitTestService, WebSearchService
  viewmodel/  MainViewModel, PdfViewerViewModel(viewA/viewB・ミラー同期),
              ViewerState(page/zoom/scroll), ThumbnailViewModel, 各ツールViewModel,
              PageEditorViewModel, UndoRedoViewModel ほか
  view/       App, MainView, PdfViewerView, PageLayoutEngine(単一/連続/見開き
              仮想化), PageNode, AnnotationNodeFactory, 各annotation Node,
              CommentPopupView, ThumbnailPanelView, ToolPanelView, SearchPanelView,
              AnnotationListView（赤入れ一覧・作業一覧で共用）, StatusBarView,
              ContextMenuBuilder, AnnotationOverlayController ほか
src/main/resources/css/app.css
src/test/java/com/ppap2/...  (JUnit 119件 + TestPdfGenerator)
```

## 6. 主要アーキテクチャ決定

- **ページ構造の真実の源は PDDocument**（PdfDocument が ReadWriteLayout 付きで同期ラップ）。ページ操作コマンドは PDPage 参照を保持し、undo は逆操作（insert/remove/rotation復元）
- **annotation はメモリモデルが真実の源**。保存時、未編集（dirty=false）annotation は元 PDAnnotation を温存し、dirty のみ再生成 → 他ツール製 annotation を破壊しない
- **描画**: `PDFRenderer.setAnnotationsFilter(a -> false)` でページ本体のみラスタライズ（annotationは二重描画防止＋PDFBoxのappearance自動生成による未編集annotation破壊を防止）。annotation は全て JavaFX ノードでオーバーレイ
- **保存**: `AppearanceStreamGenerator` が全 annotation の appearance stream を自前生成（Ink可変幅・**FreeTextはグリフのベクターアウトライン描画（フォントを埋め込まない）**・Highlight quad塗り・矢印先端・画像XObject）。NeedAppearances は使わない。FreeText の appearance に埋め込みフォントを使うと Acrobat が「埋め込みフォントを抽出できません」と警告し、フォントによってはテキストが表示されないため、アウトライン方式にしている。**上書き保存は同一ディレクトリの一時ファイルへ保存してから置換**（PDFBox は読み込み元を遅延読み込みするため、同一パスへ直接 save すると元PDFの埋め込みフォント・ストリームが破壊され Acrobat で「埋め込みフォントを抽出できません」になる）
- **画像注釈**: `Subtype=Stamp` + appearance内画像XObject + `/NM` に `ppap2-image:<uuid>` マーカー（自アプリ製=編集可 vs 他ツール製Stamp=未対応扱いの判別）
- **annotation カスタムキー**: `/PPAP2Status`(コメント状態), `/PPAP2Font`(ゴシック/明朝), `/PPAP2Rot`(メモ・画像回転), `/PPAP2Opacity`(Ink不透明度)
- **トルツメ**（仕様19）: Text Select の選択行の中央に取消線（Line）を引く。複数行は `AnnotationGroup`(UUID)で束ね、セッション内はグループ単位で選択・移動・削除・Undo。**groupId は保存PDFに含まれない**（再読込は個別annotation扱い）
- **Text Select**: `TextRectangleExtractor extends PDFTextStripper` で文字矩形（Glyph=表示空間矩形）を抽出。ドラッグ矩形→文字中心点の包含、ダブルクリック=単語、トリプル=行、Shift=範囲延長。選択行矩形を QuadPoints 化 → ハイライト/トルツメ生成
- **投げ縄の複数選択メニュー**: 投げ縄選択（LASSO）では選択を保持したまま右クリックでき、`ContextMenuBuilder.buildForSelection` が全対象に共通する操作だけを表示する（型ごとの能力集合の積）。各操作は `AnnotationViewModel` の `*All` メソッドで選択全体へ適用し、1操作 = 1 Undo（`CompositeCommand`）
- **日本語IMEのインライン入力**: JavaFX の TextInputControl は IME コンポジションを自前処理しないため、`setInputMethodRequests` + `setOnInputMethodTextChanged` を設定して `InputMethodEvent` を本文へ描き込む `view/InlineImeSupport` を用意。テキストメモのインラインエディタとコメント編集カード（CommentPopupView の TextArea）が共用。コメントカードは Popup をやめシーンルート直下のオーバーレイに置く（Popup はオーナーウィンドウのフォーカスを借りるため、Popup 内の TextArea ではメインシーンの view に IME が有効化されない）
- **分割表示**: SplitPane(vertical) に PdfViewerView を2インスタンス。ViewerState（page/zoom/scroll）独立、ミラーON時は page/scroll のみ同期（再帰防止ガードあり、ズームは独立）、Swap で状態入替
- **仮想化**: PageLayoutEngine が全ページ分のスロットを保持し、可視±3倍程度のみ PageNode 実体化、スクロールで差し替え。見開きは表紙（1ページ目）を右側単独配置
- **ペン入力**: 1ストローク=1 InkAnnotation=1 Undo。筆圧は JavaFX API に存在しないため `InkPoint.pressure` を 0.5 固定で記録（モデルは筆圧保持）。直線補正=移動平均+端点シフト（InkStrokeSmoother）
- **設定**: `java.util.prefs.Preferences` で最近のファイル（最大10）のみ永続化。リンタワードは仕様16により保存対象外（MainViewModel 内 ObservableList でセッション内のみ管理、最大20件・PDFには保存しない）
- **UndoManager**: 100操作上限、101操作目で最古を破棄。redo() は execute() 再呼び出しのため各コマンドの execute は多回呼び出し安全。Redo 履歴は新操作でクリア。検索・スクロール・ズーム・ページ移動・表示切替は Undo 対象外
- **ページ構造変更の伝播**: PageEditCommand マーカー → UndoManager afterCommandListener → MainViewModel.refreshAfterCommand → structureVersion++ → PdfViewerView（engine再構築）と MainView（thumbnailVm.rebuild）がリスン

## 7. 既知の制限・仕様上の決定

- 筆圧非対応（JavaFX公開APIに筆圧なし）→ 0.5 固定記録
- ズーム中心補正は MARGIN/GAP 定数がズーム倍率に乗らないため数pxのドリットがあり得る（許容）
- 元PDFのテキスト・画像・図形はモデルに取り込まないため編集は構造的に不可（仕様6どおり）
- スキャンPDF（文字数0ページ）は Text Select 不可、ステータスバーに「テキスト情報が存在しません」（ダイアログ無し）
- 未対応annotation 15種（Link/Popup/FileAttachment/Polygon/Polyline/Stamp/Caret/Underline/StrikeOut/Squiggly/Widget/Movie/Sound/Screen/RichMedia）: 表示のみ・選択不可・削除不可・保存時温存。appearance 持ちは一時ページ経由でラスタライズ表示、無しは破線枠+Subtypeラベル

## 8. 技術知見（PDFBox 3.0.7 / JavaFX）

### PDFBox 3 API 罠

- `Loader.loadPDF(File)`（2.x の PDDocument.load は無い）
- `PDPageTree`: `add`, `insertBefore`, `insertAfter`, `remove(int)`。`insert(PDPage,int)` は**無い**
- `PDType1Font` に static 定数は**無い** → `new PDType1Font(Standard14Fonts.FontName.HELVETICA)`
- `PDFRenderer.setRenderAnnotations` は**無い** → `setAnnotationsFilter(AnnotationFilter)`
- **PageDrawer.showAnnotation は annotation を変更する**（appearance 欠損時に自動生成、NoRotate+透過時に再構築）→ ページラスタは全 annotation 抑止
- `PDFCloneUtility` の ctor は **protected** → 浅いコピー `new COSDictionary() + addAll` + `PDAnnotation.createAnnotation` で分離
- `PDAnnotation.getAppearance()` は呼び出し毎に**新ラッパー**を返す → 同一性検証は `getCOSObject().getDictionaryObject(COSName.AP)` の COSBase 参照比較
- `COSDictionary.getDictionaryObject(COSName, Class)` は**無い** → instanceof チェック
- `TextPosition.getXDirAdj()/getYDirAdj()` は**表示空間**（CropBox左上原点・Y下向き・回転適用済み）
- `PDAnnotationStrikeout.constructAppearances(doc)` は /Rect をパディング分**拡大する**（テスト期待値は実 /Rect から導出）
- PDFBox A4 高度は 841.89。`Rectangle2D.isEmpty()` は無い（getWidth()>0 で判定）
- ARGB 指定で背景透過の BufferedImage。SwingFXUtils.toFXImage で透過保持

### JavaFX 知見

- **祖先ノードの event filter 内で `e.getX()/getY()` は picked ノード相対**（filterを付けたノードではない）→ `e.getSceneX()/getSceneY()` + `sceneToLocal` を使う
- **単一 `Platform.runLater` は pulse 先頭で CSS/layout 前に実行** → 直後のレイアウト確定後寸法が必要なら**二重 runLater**
- ScrollPane のスクロール範囲は `getViewportBounds()` の寸法で計算（scrollPane 幅高と scrollbar 分ずれる）
- Slot(StackPane) は子を引き伸ばすが Pane は子をリサイズしない → ズーム変更時に実体化済み PageNode へ明示 `updateSize(zoom)` が必要
- メニューアクセラレータは TextArea の Ctrl+Z を横取りする → root の addEventFilter + TextInputControl チェックで回避
- `ClipboardContent.put(DataFormat, Integer)` は OK。List.of は null 要素不可（Arrays.asList を使う）

### その他

- ペン座標は annotation bounds と同じくユーザー空間（/Rect と同一）で保持。Glyph は表示空間矩形 → PageCoordinateMapper で相互変換（ページ回転考慮）
- 弱参照リスナ（WeakListChangeListener）はフィールド強参照で保持しないと即GCされる
- mvnw 環境では javap で jar API 確認できる: `/c/tools/jdk-21/bin/javap.exe -cp <Windowsパス> クラス名`

## 9. ドキュメント一覧

| ファイル | 内容 |
| --- | --- |
| `specification/要求仕様.md` | 25領域の要求仕様（823行） |
| `specification/UML.md` | クラス図 |
| `specification/MVVM設計.md` | MVVM アーキテクチャ設計 |
| `docs/manual-test.md` | 手動テスト手順書（25領域全項目） |
| `docs/handoff.md` | 本ドキュメント |

## 10. リポジトリ・転送の注意

- リモート: `origin = https://github.com/Lathe-Mariel/PPAP2.git`
- **src/、pom.xml、mvnw、docs/、specification/ は必ずコミット・プッシュしてからPCを移行する**（未コミットの作業は転送されない）
- `user_test/`（実業務PDF）と `.claude/`（ローカル設定）はコミット対象外推奨（.gitignore 追加を検討）
- Claude Code のプロジェクトメモは `~/.claude/projects/C--git-PPAP2/memory/` にある。新PCで `C:\git\PPAP2` と同じパスにcloneすれば同ディレクトリをコピーするだけで引き継げる（本ドキュメントに主要知見は統合済み）
