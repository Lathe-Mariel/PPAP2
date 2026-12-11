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
- 2026-11-29: メインウィンドウの大きさ（幅・高さ）を永続化（改修）。`AppPreferences.loadWindowWidth/loadWindowHeight/saveWindowSize` を追加し、`java.util.prefs.Preferences` の `window.width` / `window.height` に保存する。`App.start` で前回値をステージへ復元し、`WindowEvent.WINDOW_HIDING` で終了時のステージサイズを保存する。閉じる操作が未保存確認でキャンセルされた場合は `WINDOW_HIDING` が発火しないため保存されない。初回起動（未保存）は従来どおり Scene の既定サイズ 1280×800
- 2026-11-29: ハイライトの見た目を Acrobat と一致させた（改修）。`user_test/hilight.pdf` の Acrobat 製ハイライトは `/CA=0.4` の半透明色を Multiply 合成で描くが、PPAP2 は `/CA` を無視して `/C` を不透明・通常合成で描いていたため、文字が隠れた濃い塗りになっていた。`PdfAnnotationReader.readHighlight` が `/CA` を色の不透明度として読み込み（`/CA` が無い旧PPAP2製ファイルは appearance の ExtGState alpha から取得）、`HighlightNode` が行矩形群を1つの塗りパス（FillRule=NON_ZERO・opacity=`/CA`・`BlendMode.MULTIPLY`）として合成するようにした。作成中のプレビューも同じ合成に統一し、保存時は `PdfAnnotationWriter.populateHighlight` が `/CA` を書き出す。回帰テストは `AnnotationRoundTripTest.acrobatHighlightOpacityIsReadFromCa` / `highlightOpacityFallsBackToAppearanceAlphaWithoutCa` / `highlightOpacityIsWrittenToCa`。PDFBox で Acrobat の appearance を描画した画像と JavaFX の画面合成を比較し、ハイライト領域の平均差 0.7% 以下で一致することを確認
- 2026-11-29: ハイライトの外枠を廃止（改修）。`HighlightNode` は塗りパスのみ（`stroke=null`）とし、作成中のマーカー型プレビュー／矩形フォールバックのプレビューも `create-preview-highlight` の `-fx-stroke-width: 0` で枠なしにした。確定後のハイライト・保存PDFの appearance には元々strokeは無い
- 2026-11-29: ハイライトの長さ（横方向サイズ）を変更できるようにした（改修）。`HighlightNode` に左右端の長さ変更ハンドル（`Cursor.H_RESIZE`）を追加し、選択中のみ表示。`AnnotationOverlayController.resizeStarted/updateHighlightResize/finishHighlightResize` が反対側の端を固定して行矩形群を横方向に比例拡縮し、確定時に1 Undo（`AnnotationViewModel.commitHighlightResize`）として登録する。`HighlightAnnotation.setQuads/copyQuads` を追加し、bounds を再計算。縦方向（行の位置・高さ）と移動は従来どおり変更しない。保存時は既存の QuadPoints 書き出しで /Rect も更新される。テストは `HighlightAnnotationTest`（2件）/ `HighlightResizeTest`（2件）/ `HighlightResizeGeometryTest`（2件）/ `AnnotationRoundTripTest.resizedHighlightQuadsAreSavedAndReloaded`
- 2026-11-29: 右サイドパネル（検索・作業一覧・赤入れ一覧）の表示状態を永続化（改修）。`AppPreferences.loadShowSearchPanel/loadShowWorkList/loadShowRedlineList/savePanelVisibility` を追加し、`java.util.prefs.Preferences` の `panel.search.visible` / `panel.workList.visible` / `panel.redlineList.visible` に保存する。`MainView` は起動時にメニューのチェック状態へ復元し、メニュー切替・各パネルの「×」で保存する。未設定時の既定は 検索=表示・作業一覧=表示・赤入れ一覧=非表示（従来どおり）
- 2026-11-29: リンタ検索の「削除」ボタンを廃止し、リストアイテムの右クリックメニューへ移動（改修）。`SearchPanelView` のリストボックス下の削除ボタン行を削除し、`LinterWordCell.setOnContextMenuRequested` で右クリックした行を選択して「削除」項目を表示する（`ContextMenuTracker.show` 経由）。削除処理は `SearchPanelView.removeWord` に共通化し、リンタON中は即座に再検索する
- 2026-11-29: リンタ検索のアイテム右クリックメニューに「色選択」を追加（改修）。クリックすると、ダブルクリック時と同じく色見本の位置に重ねた ColorPicker のパレットを開く（`LinterWordCell.openColorPicker` に共通化）。メニューは「色選択」／区切り線／「削除」の構成
- 2026-11-29: テキストメモの見た目を Acrobat Reader と一致させた（改修）。`user_test/textbox.pdf` の緑色 FreeText は Acrobat が生成した appearance stream（アウトラインテキスト）で表示されるが、PPAP2 は本文を Yu Gothic で中央揃えに再レイアウトしていたため、行数・位置・フォントが異なり枠外へはみ出していた。`TextMemoNode` は、本文・フォント・色・不透明度・回転・表示サイズが読み込み時と同じテキストメモについて、appearance stream を画像（4倍）として表示するようにした。移動（位置のみ）では画像を維持し、内容・スタイル・サイズの変更で自前描画へ切り替える。保存で appearance が再生成された場合は新しい appearance を読み直す。`UnsupportedAppearanceRenderer` に描画倍率指定を追加し、キャッシュキーへ appearance stream と倍率を含めた。テストは `UnsupportedAppearanceRendererTest.invalidatesCacheWhenAppearanceStreamIsReplaced` / `TextMemoNodeAppearanceTest.cleanMemoShowsAppearanceAndFallsBackOnTextChange`
- 2026-11-29: 復号できるが構造が壊れた埋め込みフォントも保存時に取り除くよう修正（改修）。`user_test/textbox.pdf` の `XVULBY+KozMinPr6N-Regular`（FontFile3 / CIDFontType0C）は Flate 復号自体は成功するが CFF として解析できず、Acrobat で「埋め込みフォント…を抽出できません」と警告されていた。従来の `repairBrokenEmbeddedFonts` はストリーム復号可否しか見ていなかったため未検出だった。`PdfBoxDocumentAdapter.isUsableFontProgram` を追加し、FontBox の `CFFParser` / `TTFParser` / `OTFParser` で実際に解析できるかを確認し、解析できない `/FontFile2`・`/FontFile3` をディスクリプタから取り除く（`/FontFile` は従来どおり復号可否のみ）。回帰テストは `OverwriteSaveTest.saveRemovesStructurallyBrokenCffFont`。`user_test/textbox.pdf` をPPAPで保存すると修復件数1になり、該当フォントプログラムが除去されることを確認
- 2026-11-29: PDFのない余白をドラッグしてスクロールできるようにした（改修）。`PdfViewerView` にパン処理を追加し、プレス位置が `PageNode`（ページ）でも `ScrollBar` でもない場合に限り、ドラッグ量に応じて `hvalue`/`vvalue` を移動する。ページ上の注釈操作・Text Select・スクロールバー操作は従来どおり優先。掴んだ内容をドラッグする向き（マウスと逆方向）にスクロールし、ドラッグ中は `CLOSED_HAND` カーソルを表示する。ページ上でドラッグしてもスクロールしないことをイベントシミュレーションで確認
- 2026-11-29: 矢印の矢じりが Acrobat Reader で欠ける問題を修正（改修）。`LineAnnotation` の外接矩形（/Rect・AP BBox）が線分±線幅のみで、横向きの線では矢じり（±max(8,線幅×3)×sin28°）が上下にはみ出し、Acrobat が AP を BBox でクリップしていた。`boundsOf` が矢じりの三角形を含めて外接矩形を計算するようにし、`setEndpoints/setArrowStyle/setStrokeWidth` でも再計算する。旧バージョンが保存した矢印は `isLegacyArrowBounds`（旧形式の外接矩形）を検出して保存時に再生成する（`PdfAnnotationWriter.needsArrowBoundsRefresh`）。`user_test/arrow.pdf` を保存し直すと矢じりの三角形が完全に表示されることを確認。テストは `LineAnnotationTest`（3件）/ `ArrowAppearanceTest`（1件）
- 2026-11-30: 矢印の形状を Acrobat Reader の ClosedArrow に合わせた（改修）。`user_test/arrow_acrobat.pdf` の Line annotation を解析し、矢じりは **半幅 = 線幅×4.5・半角30°（長さ = 半幅/tan30°）**、パス先端は線端から**線幅分内側**（ストロークのマイターが線端に一致）とし、**線色で塗りつぶし＋ストローク**（PDF の `b` 演算子）する形状に変更。幾何計算を `LineAnnotation.arrowHead` / `arrowTrim` / `effectiveStrokeWidth` に集約し、保存PDF（`AppearanceStreamGenerator`）と画面表示（`ShapeNode`）で共用。`PdfAnnotationWriter.populateLine` は /IC（塗りつぶし色）を /C（線の色）と同じに設定する。前バージョンの矢印は `isPreviousArrowBounds`（旧形状の外接矩形）を検出して保存時に Acrobat 形状へ再生成する。テストは `LineAnnotationTest`（4件）/ `ArrowAppearanceTest`（1件、/IC=/C を含む）
- 2026-11-30: 「矢印の設定」ダイアログに始点・終点のラインエンディング選択を追加（改修）。`LineEnding`（なし・閉じた矢印・開いた矢印・突き合わせ・ひし形・円形・四角形）を新設し、`LineAnnotation` を始点/終点の2つのエンディングで保持するように変更（`ArrowStyle` は廃止）。`PenSettings` に始点/終点を追加し、矢印ツール右クリックの設定ダイアログに「始点」「終点」リストを表示（Acrobat の名称）。設定は `AppPreferences` の `shape.startEnding.3` / `shape.endEnding.3` に永続化し、新規矢印の作成時に使用する。描画は `AppearanceStreamGenerator`（保存PDF）と `ShapeNode`（画面）で共通の幾何（閉じた矢印は Acrobat 形状、開いた矢印・突き合わせ・ひし形・円形・四角形は Acrobat/MuPDF 準拠の寸法）を使い、塗りつぶし色は線色。既存の古い矢印は保存時に新形状へ再生成。テストは `LineAnnotationTest`（6件）/ `AnnotationRoundTripTest.lineEndingStylesRoundTrip` / `AnnotationEntryTest` 更新
- 2026-11-30: 矢印の本体線が矢じり先端からはみ出さないよう、矢印エンディング側の線端を線幅分内側（矢じりのパス先端）まで短縮した（改修）。`LineAnnotation.lineTrim` を追加し、`AppearanceStreamGenerator`（保存PDF）と `ShapeNode`（画面）で閉じた矢印・開いた矢印の線端を短縮する。Acrobat の appearance（線分が三角形のパス先端で終わる）と同じ。テストは `LineAnnotationTest.lineTrimShortensOnlyArrowEndings`
- 2026-11-30: 直線オブジェクトのコンテキストメニューに「矢なし」を追加（改修）。`ContextMenuBuilder` の単体・複数選択メニューで、始点・終点をともに「なし」にする（1 Undo）。テストは `AnnotationViewModelMultiTest.lineEndingsCanBeClearedToNoneAsOneUndo`
- 2026-11-30: 矢印選択時のハンドル位置を調整（改修）。四角・円・突き合わせ・ひし形のエンディングは線端を中心に描画されるためハンドルが図形と重なっていた。`ShapeNode.handlePosition` を追加し、これらのエンディング側のハンドルを線端から外側へハンドル幅（`HANDLE_SIZE`=8）だけ移動する。閉じた矢印・開いた矢印・なし は従来どおり線端。ドラッグ時は押下位置と実際の端点の差を保持して追従させ、端点が跳ばないようにした（`AnnotationOverlayController.lineResizeOffset`）。テストは `ShapeNodeHandleTest`（3件）
- 2026-11-30: テキストメモ選択中に他のツールへ切り替えたら、テキストメモの選択を解除する（改修）。`AnnotationViewModel.deselectTextMemos` を追加し、`MainViewModel` のツール変更リスナで SELECT 以外のツールへ切り替えたときに呼び出す。ページ／annotation 押下時にも非SELECTツールなら同じ解除を行う。テキストメモ以外が同時に選択されている場合はその選択は維持する。テストは `TextMemoToolDeselectionTest` / `AnnotationViewModelMultiTest.deselectTextMemosKeepsOtherSelections`
- 2026-11-30: 分割表示時に各ビューへ「ページ選択」フローティングパネルを表示（改修）。`PdfViewerView` が自ビュー専用のページ移動・ページ数・ズームのパネルを持ち、スクロール／ズームで表示し4秒で自動非表示（`FloatingPanelView`）する。パネルのページ・ズームは各 `ViewerState` に連動し、操作もそのビューだけに作用する。`MainView` が分割領域全体に重ねていた単一のパネルは廃止。非分割時は従来どおり1つのパネル。
- 2026-11-30: 分割＋ミラー表示で「次ページ」が効かないことがある問題を修正（改修）。原因は (1) ページ移動でスクロール位置を設定した直後にスクロール追跡が走り、反映前の可視ページでページ番号を元へ戻していた、(2) ページ先頭へのスクロールで直前ページの下端がビューポート上端と丸め誤差で重なり「最上位ページ」と判定されることがあった、(3) 見開き表示では右ページ（例: 3ページ目）が同じ見開きの左ページ（2ページ目）として追跡され、2→3 の移動が 2 に戻っていた。`PageLayoutEngine.getTopVisiblePage` を上端1px内側で判定するよう変更し、`PageLayoutEngine.isPageVisible` を追加。`PdfViewerView` はページ移動直後の2パルス間スクロール追跡を抑止し（`pageScrollSettling`）、見開きでは現在ページが見開き内に残っている間は追跡で戻さない。ページ高さが異なるPDF・拡大率0.25〜4.0・連続/単ページ/見開き・ミラー（上下で拡大率が異なる）で次ページが進むことをイベントシミュレーションで確認。テストは `PageLayoutEngineTopPageTest`（1件）
- 2026-11-30: 赤入れ一覧にポップアップノート表示トグルとコピーアイコンを追加（改修）。パネル右上のコメントアイコン（`/image/comment_icon.png`）で表示On/Offを切り替え、Onのとき `/Contents` を持つアイテム（FreeText・Commentは本文欄と重複するため除外）のノートを一覧に表示する。ポップアップノートを持つ行を選択すると、内容をクリップボードへコピーするコピーアイコン（⧉）を表示する（表示On中のみ）。`MainViewModel.entryPopupNote` を追加。テストは `AnnotationEntryTest.popupNoteIsReadFromOriginalContents`
- 2026-11-30: 赤入れ一覧の行を幅に合わせて折り返し、横スクロールバーを非表示にした（改修）。`AnnotationListView.EntryCell` の行幅をセル幅に合わせ、本文・ポップアップノートの Label を折り返すようにした。従来の本文の高さ制限（56px）を外し、長い文字列も全行表示する。赤入れ一覧（`annotation-list-redline`）の横スクロールバーは CSS で非表示（縦スクロールバーは一覧の移動用に残す）
- 2026-11-30: 赤入れ一覧の選択行に表示するコピーアイコンを修正（改修）。従来の文字「⧉」は環境のフォントにより正しく表示されなかったため、`SVGPath`（重なった2枚の紙）で描く18x18のアイコンに変更し、右端から少し内側（右10px・左4px）へ配置した。`HBox.setMargin` で余白を設定
- 2026-11-30: 赤入れ一覧でポップアップノートを表示したとき、マウスホイールで最下部までスクロールできないことがある問題を修正（改修）。原因は JavaFX `ListView` の VirtualFlow が、未実体化セルの高さを表示前の（ノート非表示時の）高さで見積もるため、ノート表示でセルが高くなっても総高が更新されず、スクロールバーが最大でも末尾セルが実体化されないこと。コメント表示トグル切替後に `list.refresh()` の2パルス後、`AnnotationListView.primeCellHeights` で現在の先頭セル位置を記憶して `scrollTo(末尾)` → `scrollTo(元の位置)` を実行し、可変高さセルの実寸を確定させてから元のスクロール位置へ戻す（`user_test/fixlist.pdf`・24件中14件にノート、で末尾到達を確認）。実際のホイール `ScrollEvent` を60回発火してスクロールバー value=max・末尾セル実体化／表示を確認済み。テストは既存199件
- 2026-12-02: Acrobat のハイライト色ペン（Ink）の見た目を PPAP2 の画面表示でも再現（改修）。`test2/B1.pdf` の Acrobat 製 Ink は appearance stream を `/BM /Multiply`（ExtGState）で描いており、PPAP2 がその appearance をラスタライズして通常合成（SRC_OVER）で重ねていたため、黄色・緑のハイライトが下の文字を覆っていた。`UnsupportedAppearanceRenderer.appearanceBlendMode` で appearance の `/BM` を読み、`InkNode` が保存済み外観の ImageView と編集中のベクター描画に同じ JavaFX `BlendMode` を適用する。`InkAnnotation` に `multiplyBlend` を保持し、`AppearanceStreamGenerator.generateInk` が編集後の appearance 再生成時にも Multiply を書き出す（保存後の Acrobat 表示を維持）。回帰テストは `AnnotationRoundTripTest.acrobatMultiplyInkBlendIsReadAndPreserved`。B1.pdf 全4ページを PDFBox のページ描画（リファレンス）と、AP画像＋Multiply合成で再現した PPAP2 表示で比較し、平均差 0.02/255 以下で一致することを確認
- 2026-12-02: 他のツールで保存した手書き（Ink）を編集すると線が太くなる問題を修正（改修）。`test2/B1.pdf` の Acrobat ハイライトは `/BS /W=12` だが、appearance は実幅6ptの塗りつぶしポリゴン（`/W=8` は実幅4pt）で、PPAP2 が `/W` をそのまま描画幅に使っていたため、移動・色変更で約2倍に太くなっていた。`UnsupportedAppearanceRenderer.appearanceStrokeWidth` が appearance の `w` 演算子（実際のストローク幅）を読み、塗りつぶしのみ（`w` が無い・0）の場合は Multiply 合成（ハイライト）に限り `/W` の半分を実幅とする。`PdfAnnotationReader.readInk` がこの実幅をモデルへ読み込み、画面表示（`InkNode` のベクター描画）と保存時の appearance 再生成に使う。回帰テストは `AnnotationRoundTripTest.otherToolInkUsesDrawnAppearanceWidthNotBorderWidth`。B1.pdf のハイライトを移動して保存し、PDFBox 描画で元の帯幅 7.5pt に対し 7.25pt（同等）であることを確認
- 2026-12-02: 他のツール製の「取消し線」（Subtype=StrikeOut）を選択できるようにした（改修）。従来は未対応 annotation（表示のみ・選択不可）だったが、`StrikeoutAnnotation` を新設し、Highlight と同じテキストマークアップとして QuadPoints（行矩形群）・色・線幅・不透明度・ポップアップノートを保持する。`StrikeoutNode` が各行矩形の中央高さに Acrobat appearance と同じ直線を描き、`AnnotationHitTestService`（通常選択・投げ縄）と赤入れ一覧／作業一覧の対象になる。コンテキストメニューは色変更・ポップアップノート・削除（移動は行わない）。`PdfAnnotationReader/Writer/AppearanceStreamGenerator` が読み込み・保存（編集時のみ appearance 再生成）に対応し、未編集の annotation は元の /AP を温存する。回帰テストは `AnnotationRoundTripTest.strikeoutIsReadAsSelectableAndRoundTrips`（選択ヒット・色変更の保存・QuadPoints 維持）。未対応 annotation の検証は Underline に切り替えた（`TestPdfGenerator.generateForeignAnnotationPdf`）
- 2026-12-02: annotation のコンテキストメニュー「色」に「黄」を追加（改修）。`ContextMenuBuilder` の `COLOR_LABELS` / `COLOR_VALUES` に黄（`#FFFF00`）を加え、単体・複数選択（投げ縄）の共通「色」サブメニューを 赤・青・緑・黄・黒 の5色にした。塗りつぶし色・境界線色メニューは従来どおり（黄は追加しない）
- 2026-12-02: 「設定」ダイアログに「コンテキストメニューにプロパティを表示する」チェックボックスを追加（改修）。`AppPreferences.KEY_CONTEXT_MENU_PROPERTIES`（既定 false）と `ToolPanelViewModel.showContextMenuProperties` で保持し、ON のとき全オブジェクト（コメント・テキスト・ハイライト・取消し線・手書き・直線/四角/円・画像）の右クリックメニュー末尾に「プロパティ...」を追加する。新規 `PropertiesDialog` が読み取り専用で種類・PDF種別・ページ・作成者・位置・サイズ・色・ポップアップノートに加え、種別ごとの項目（本文・状態・作成日時、フォント・行間・回転、行数、線幅、不透明度、ストローク数、始点/終点/線端、画像形式・回転など）を表示する。複数選択時は全オブジェクトをまとめて表示。回帰テストは `PropertiesDialogTest`（3件）
- 2026-12-02: 投げ縄ツールで Ctrl 押下中の選択を、外接矩形ではなくオブジェクトの実形状で判定するようにした（改修）。`AnnotationHitTestService.lassoHits(..., boolean objectGeometry)` を追加し、手書きはストローク線分（線幅考慮）、直線は本体線分＋両端のエンディング形状、四角・円は輪郭、ハイライトは行矩形群、取消し線は中央線で判定する（テキストメモ・画像・コメントアイコンは外接矩形＝オブジェクト領域）。`AnnotationOverlayController.finishLasso` がマウスリリース時の Ctrl 状態を渡す。回帰テストは `AnnotationHitTestServiceTest`（6件）
- 2026-12-02: 赤入れ一覧を複数アイテム選択できるようにした（改修）。`AnnotationListView` は赤入れ一覧（`withCommentToggle=true`）のとき `SelectionMode.MULTIPLE` とし、Ctrl/Shift クリックの選択全体を `MainViewModel.jumpToEntries` で PDF 側へ反映する。逆方向は `MainViewModel.findEntriesForSelection` で選択中 annotation に対応する全行を求め、`syncing` フラグで再入を抑止しつつ一覧の選択をまとめて更新する（フォーカス行を維持し、一覧起点のジャンプではスクロールしない）。一覧再構築や作成者絞り込みで選択が一時的に空になっても PDF 側の選択は解除しない。作業一覧は従来どおり単一選択。回帰テストは `AnnotationEntryTest.findsAllEntriesForMultipleSelectedAnnotations` / `MainViewModelMultiSelectionTest`
- 2026-12-02: ソースコードに Apache License 2.0 を明記（改修）。全 `src/**/*.java` と `src/main/resources/css/app.css` の先頭に SPDX 識別子 `Apache-2.0` と Apache License 2.0 のボイラープレートを付与し、リポジトリ直下に `LICENSE`（Apache License 2.0 全文）を追加、`pom.xml` に `<licenses>` を宣言した。著作権者名（Copyright 行）は指定が無いため含めていない。あわせて「ヘルプ」−「バージョン情報」ダイアログに「現在のバージョンは0.1」「PPAP2はApache License 2.0で提供されています」とライセンス URL（https://www.apache.org/licenses/LICENSE-2.0.txt）を表示し、ヘッダーの「PDF校正・レビューシステム」を削除した
- 2026-12-02: Windows 11 向け実行可能 Fat JAR のビルド設定を追加（改修）。`maven-shade-plugin` を `package` フェーズに追加し、`Application` を継承しない `com.ppap2.view.Launcher` を Main-Class にして、JavaFX 22.0.2（Windows ネイティブ DLL）と PDFBox 3.0.7 を同梱した `target/ppap2-0.1.0-SNAPSHOT-windows-fat.jar` を生成する。`module-info.class`・署名ファイルを除外し、`META-INF/services` をマージ。プロジェクトの Apache License 2.0 本文も `META-INF/LICENSE-PPAP2.txt` として同梱。`java -jar` で起動し、8秒以上ウィンドウが維持されることを確認（JavaFX を classpath から起動する際の警告のみ）。実行には Java 21 が必要
- 2026-12-02: 右サイドパネルのサイズ調整を永続化（改修）。右側パネル内の各パネル（検索・作業一覧・赤入れ一覧）の高さ比率を `AppPreferences.loadRightPanelWeight/saveRightPanelWeights`（`panel.weight.search` / `panel.weight.workList` / `panel.weight.redlineList`）へ保存し、`MainView.updateRightPanel` が表示切替時に均等配分ではなく前回の比率で復元する。`SplitPaneDividerLayout`（純粋計算）で重み⇔`SplitPane` の累積分割位置を変換する。`SplitPane` の Divider はスキン生成時に作られるため `getDividers()` の変更を監視して位置リスナを付け、ドラッグ中は 500ms の `PauseTransition` で待ってから保存する（プログラム側の `setDividerPositions` はフラグで抑止）。PDF表示領域との横方向の幅比率も同じ経路で自動保存し、従来どおり終了時（`WINDOW_HIDING`）にも保存する。回帰テストは `SplitPaneDividerLayoutTest`（7件）
- 2026-12-02: 円（Circle）の描画を Acrobat Reader に合わせ、塗りつぶし色を追加（改修）。参照 `user_test/A1.pdf` の Acrobat 製 Circle は `/Rect` から **1pt 内側**の楕円を `/IC`（塗りつぶし色）で塗りつぶしてから枠線を描く（appearance は `RG`/`rg` ＋ `b`、線幅は `/BS /W` の 0.2 のまま）。`CircleAnnotation` に `fillColor`（null=カラーなし）を追加し、`PdfAnnotationReader.readCircle` が `/IC` を読む（`/ca`≒0 は塗りつぶしなし）。`PdfAnnotationWriter` は `/IC` を保存し、`setBorderWidth` の下限を 0.3→0.1 にして他ツールの細い線を太らせない。`AppearanceStreamGenerator.generateCircle` と `ShapeNode` は `CircleAnnotation.appearanceInset(w,h)`（最大1pt）で内側に楕円を描き、塗りつぶしがあれば `closeAndFillAndStroke`（b）／画面は `Ellipse.setFill` で描く。右クリックメニュー（単体・複数選択）に「塗りつぶし色」（カラーなし／白／赤／青／緑／黒、1操作=1 Undo）を追加し、`PropertiesDialog` にも表示。Ctrl 投げ縄は塗りつぶし円の内側も領域として判定する（`AnnotationHitTestService.circleIntersects`）。回帰テストは `CircleFillAppearanceTest`（3件: /IC 読込・塗りつぶし appearance と 1pt 内側・塗りつぶしなしの枠線のみ）
- 2026-12-02: 「テキスト」ツールで生成するテキストボックスのプロパティ「スタイル」を既定で「境界線なし」にした（改修）。Acrobat の「テキストボックスのプロパティ」の「スタイル」は `/BS` を参照し、境界線なしは `/BS << /W 0 >>` と `/Border [0 0 0]` で表す（`user_test/A.pdf` の Acrobat 製 FreeText で確認）。PPAP2 はこれまで `/BS` を書かず、Acrobat では既定の「実線」とみなされていた。`PdfAnnotationWriter.populateTextMemo` → `setTextMemoBorderAppearance` で、境界線色が無いメモには線幅0の `/BS` と `/Border [0 0 0]` を書き、境界線色があるメモでは他ツール由来の `/BS /W 0` を除去して Acrobat の既定（実線・1pt）に戻す。モデルの既定（`BorderStyle.NONE`・境界線色なし）は従来から変更なし。回帰テストは `TextMemoDefaultStyleTest`（3件: 新規メモの /BS /W 0 と /Border、Acrobat 製の境界線なしメモを編集しても維持、境界線色ありでは W0 を残さない）
- 2026-12-02: テキストツールで新規作成したテキストボックスを、未入力のまま ESC で取り消したら削除するようにした（改修）。従来は ESC でエディタを閉じるだけで、空の FreeText と「テキストメモ追加」の Undo 履歴が残っていた。`AnnotationViewModel.beginTextMemo`（ページへ仮配置・履歴未登録）/`commitNewTextMemo`（`UndoManager.addExecuted` で追加1 Undo）/`cancelNewTextMemo`（履歴を残さず除去）を追加し、`AnnotationOverlayController.createTextMemo` は仮配置＋`TextMemoNode.startEdit(vm, true)` を使う。`TextMemoNode.handleEscape` は、新規作成（newDraft）かつ未入力なら `cancelNewTextMemo`、入力済みなら確定、既存メモなら従来どおり `cancelEdit`。新規作成中の編集ハンドルによるリサイズは、確定時の追加 Undo が最終サイズを含むため別途履歴登録しない。通常の `addTextMemo` はテスト・既存呼び出し用に残す。回帰テストは `TextMemoDraftTest`（2件: 空ドラフトの取り消しで注釈も履歴も未保存マークも残らない・確定で1 Undo追加）
- 2026-12-02: テキストボックスの「境界線の色」「境界線スタイル」を標準の PDF プロパティとして保存し、Acrobat の描画・プロパティ表示に合わせた（改修）。`PdfAnnotationWriter.setTextMemoBorderAppearance` は、境界線あり（境界線色とスタイルが両方有効）のとき `/BS << /W 1 /S /S|/D /D [dash] >>` と `/Border [0 0 1]` を書き、実線は `/S /S`、破線・一点鎖線・二点鎖線は `/S /D`＋`PPAP2Border` のダッシュパターン（3 2／5 2 1 2／5 2 1 2 1 2）を `/D` に書く。境界線なしは従来どおり `/W 0`・`/Border [0 0 0]`。`PdfAnnotationReader.standardBorderStyleOf` はカスタムキーが無い他ツール製メモの `/BS /S`（S/D）と `/D` の要素数から 実線／破線／一点鎖線／二点鎖線 を推定し、画面表示にも反映する。appearance stream も同じダッシュパターンで境界線を描くため Acrobat の描画と一致する。回帰テストは `TextMemoDefaultStyleTest`（標準スタイル書出・Acrobat 破線の読込）/ `AnnotationRoundTripTest.textMemoBorderStyleRoundTrip`（/BS /S /D・/D の保存）
- 2026-12-02: Acrobat でテキストボックスを移動すると背景色・描画スタイルが変わる問題を修正（改修）。参照 `user_test/A3.pdf`。原因は Acrobat の FreeText の色の持ち方が PPAP2 と異なり、移動時に appearance を再生成すると **`/C` を背景（塗りつぶし）色、`/DA` の最後の非ストローク色を境界線色、`/DS` の `color` をテキスト色** として使うため。従来は `/C`=境界線色・`/DA`=テキスト色・`/IC`=塗りつぶし色で保存しており、移動後に背景が境界線色になり、境界線がテキスト色になっていた。`PdfAnnotationWriter.populateTextMemo` を Acrobat 準拠に変更（`/C`=塗りつぶし、`/IC` も互換のため同色、`/DA` の色=境界線色（境界線なしはテキスト色）、`/DS` に `color`・`font-family`・`font-size` 等を書く）。`PdfAnnotationReader.readTextMemo` は `/DS` の有無と `PPAP2Font` で新旧を判別し、旧 PPAP2 は従来の `/C`=境界線・`/IC`=塗りつぶし・`/DA`=テキスト、Acrobat/新 PPAP2 は Acrobat の持ち方で読む（`backgroundOf`・`lastNonStrokingColorFromDa`・`colorFromDs`）。`PdfAnnotationWriter.needsAppearanceRefresh` は旧 PPAP2 の `/DS` 無しテキストメモを未編集でも新形式へ移行する。回帰テストは `TextMemoDefaultStyleTest.oldPpapMemoIsMigratedToAcrobatColorMappingOnSave` / `acrobatDashedBorderStyleIsReadFromStandardBs`、`AnnotationRoundTripTest.textMemoFillBorderAndOpacityRoundTrip` 更新（`/C`=背景・`/DA`=境界線・`/DS`=テキスト色）
- 2026-12-02: テキストボックスの本文を編集したとき、枠（境界線）を本文に合うサイズへ自動調整するようにした（改修）。`TextMemoNode.commitEdit` が本文変更時に `autoFittedBounds` で新しい枠を計算し、`AnnotationViewModel.changeMemoText(memo, text, bounds)` で本文と枠を **1 Undo** として登録する（新規作成ドラフトは追加 Undo に最終サイズを含める）。幅・高さの両方を調整し、改行区切りの最長行に合わせて折り返し幅（0/180度=幅、90/270度=高さ）を伸縮、もう一方は折り返した行数に応じて伸縮する。幅の上限はページ内で取れる長さ（`maxWrapLength`）で、ページ端に達する本文は折り返して高さが伸びる。計測は画面上の `javafx.scene.text.Text` と同じフォント・行間で行い、最小 20pt。基準位置は 0度=左上、180度=右下、90度=右上、270度=右下。本文が空のときは枠を維持する。回帰テストは `TextMemoAutoFitTest`（8件: 幅の縮小/ページ内での拡大・ページ端での折り返し・複数行・0/90/180/270度）と `TextMemoDraftTest.textAndAutoFittedBoundsAreOneUndo`
- 2026-12-02: 選択ツールで **Shift+クリック** により複数選択できるようにした（改修）。`AnnotationViewModel.toggleSelection` を追加し、未選択なら選択へ追加・選択済みなら解除する。グループ化された annotation は構成メンバー全体を単位に扱い、別ページの選択がある場合はそのページの選択を置き換える。`AnnotationOverlayController` の Select ツール経路（ノード上の `pressed` とバウンディングボックス内の `handlePagePressed`）で Shift を判定し、追加後は選択全体をドラッグ移動できるよう `moveTargets` を設定。何もない場所の Shift+クリックでは選択を解除しない。ダブルクリックの2回目で追加→解除が往復しないようトグルは単クリック時のみ、Shift+ダブルクリックでのテキスト編集も抑止する。長押しメニューは Shift 中は無効。回帰テストは `AnnotationViewModelShiftSelectionTest`（3件: 追加/解除・グループ単位・別ページの置き換え）
- 2026-12-02: 選択した手書き（Ink）を4隅のハンドルで拡大縮小できるようにした（改修）。`InkNode` に `ImageNode` と同様のリサイズハンドルを追加し、選択中のみ表示・操作可能にした。`AnnotationOverlayController.resizeStarted` に Ink 分岐を追加し、ドラッグ中は `AnnotationViewModel.resizeInkDirect` → `InkAnnotation.scaleTo` でストロークの点列を外接矩形に合わせて比例拡縮（線幅パディングを除いた内容範囲を写すため、再計算後の外接矩形がドラッグ矩形と一致）。確定時は `commitInkResize` がドラッグ前のストローク複製を `PropertyChangeCommand("リサイズ")` として登録し、点列と外接矩形をまとめて1 Undo で戻せる。線幅は変えない。最小サイズは線幅パディング（2×線幅+1）以上。回帰テストは `InkAnnotationScaleTest`（3件）/ `InkResizeTest`（2件）/ `InkResizeRoundTripTest`（保存・再読込）/ `InkNodeResizeHandleTest`（表示切替）
- 2026-12-02: 複数選択したオブジェクトのグループ化・グループ化を解除を追加した（改修）。`AnnotationViewModel.groupSelection/ungroupSelection` は既存グループを構成メンバー全体に展開して同一ページのオブジェクトを1つの UUID にまとめ、`undoManager.execute(new PropertyChangeCommand(...))` で1 Undo にする（グループIDは保存PDFに含まれないため未保存マークは立てない）。`ContextMenuBuilder.buildForSelection` の右クリックメニューに「グループ化」「グループ化を解除」を追加（全員が同じグループなら解除のみ）。作業一覧は `AnnotationEntry` に `members` を追加し、同一グループを1行（種別「グループ」・概要「N件（種別）」）にまとめる。グループ行のジャンプは全メンバーを選択し、`findEntriesForSelection`/`isWorkListItem` はメンバーのいずれかが選択されていれば一致とする。グループ行の「取り消し」は全メンバー（生成物は削除・既存物は作業前へ復元、削除済みは位置の後ろから復元）を1 Undo で処理する（`CompositeCommand` の `registerCanceled`/`trackRestoreCancel` 再帰対応も追加）。回帰テストは `AnnotationGroupingTest`（3件）/ `AnnotationEntryTest.groupEntryMatchesAnyMemberSelection`
- 2026-12-02: 選択ツールの複数選択時に「グループ化」が表示されない問題を修正（改修）。原因は (1) ノードの `pressed` が右クリックでも `annotations.select(model)` して Shift+クリックの複数選択を崩していた、(2) コンテキストメニューの複数選択分岐が投げ縄ツール限定だったこと。`pressed` は非プライマリボタンでは選択を変更せず即 return し、`showContextMenu`/`handleContextMenuRequested` の複数選択分岐を SELECT ツールにも適用した（選択中のオブジェクトまたは余白の右クリックで選択全体のメニュー、未選択オブジェクトはそのオブジェクトのメニュー）。また `ContextMenuBuilder.build` の単体メニューにも、グループ化されたオブジェクトなら「グループ化を解除」を追加。表示条件は `ContextMenuBuilder.canGroup/canUngroup` に抽出し、`ContextMenuGroupingTest`（4件: 複数選択・グループ化済み・混在・単体）で検証
- 2026-12-02: 投げ縄ツールで選択済みオブジェクトをドラッグ移動できるようにした（改修）。`AnnotationOverlayController.pressed` の LASSO 分岐で、押したノードが選択済みなら `moveTargets = 選択全体` にしてドラッグ移動を開始（投げ縄は開始しない）。バウンディングボックス内のページ起点クリックも `handlePagePressed` の LASSO 分岐で `hitSelected(display)` を判定し、選択済みなら移動、未選択・余白なら `beginLasso`。移動のライブ反映・確定（1 Undo）は既存の `translateDirect` / `commitMove` を共用し、複数選択・グループは選択全体をまとめて移動する。回帰テストは UI 操作のため既存テスト + 手動確認（投げ縄移動・複数移動・余白から投げ縄再開）
- 2026-12-02: 投げ縄ツールのドラッグ移動判定を、選択済みオブジェクトの**矩形範囲**に統一した（改修）。`AnnotationOverlayController.hitMoveableSelected` を追加し、ノードの実形状ではなく表示空間の外接矩形が押下点を含むかで移動開始を判定する（移動不可のハイライト・取消し線は除外）。ノード起点（`pressed`）・ページ起点（`handlePagePressed`）の両方で同じ判定を使い、`pressed` の LASSO 分岐はノードが選択済みかではなく矩形ヒットで判断する。投げ縄で移動を始める場合は `deselectTextMemos` を抑止し、選択に含まれるテキストメモもまとめて移動できるようにした。テストは UI 操作のため手動確認（矩形内の余白から移動・複数移動・テキストメモを含む移動・移動不可のみの場合は投げ縄）
- 2026-12-02: 投げ縄ツールで **Shift 押下時は選択に追加** するようにした（改修）。`beginLasso(display, additive)` が Shift 時に既存の選択を `lassoBaseSelection` に控えて解除せず、`finishLasso` が `unionSelection(base, hits)` で既存選択＋新規ヒットを重複なく合成して `selectMultiple` する。Shift 中は選択済みオブジェクトの矩形内から始めても移動にせず追加選択の投げ縄にし、`deselectTextMemos` も抑止して選択全体（テキストメモ含む）を維持する。`unionSelection` は純粋関数として `LassoSelectionUnionTest`（2件）で検証
- 2026-12-05: 「参照オーバレイにPDFを読み込み」を実装（改修）。`MainViewModel.loadReferenceOverlay` が別 PDF を読み込み、`PdfAnnotationReader` でモデル化した各 annotation を現在のページ座標系へ複製して `referenceItems`（「参照」タブ）へ登録する。読み込んだ PDF は表示用モデル作成後に閉じ、書き出しは行わない。参照オブジェクトは `AnnotationOverlayController` が `PageNode.getReferenceOverlay()` 上に半透明の透過ウィンドウとして描画し、「反映」で `AddAnnotationsCommand` により現在の PDF へ追加（作業一覧にも反映）、「×」／Delete で表示上だけ削除する。赤入れ一覧 `AnnotationListView` は「編集」「参照」「AI校正」タブを持ち、タブとポップアップノート表示・作成者検索アイコンを同じコンテナに配置。AI校正結果も `aiItems` として同じ透過ウィンドウ／タブで扱い、「反映」で annotation 化する。回帰テストは `ReferenceOverlayTest`（4件）
- 2026-12-05: AI校正レイヤの表示/非表示を「表示」メニューの「AI校正レイヤ表示」へ移した（改修）。従来の「拡張」－「AI校正非表示/表示」（結果があるときだけ表示する MenuItem）を廃止し、`CheckMenuItem` を `PdfViewerViewModel.aiReviewVisible` へ双方向バインドした。非表示時は AI校正オブジェクトの選択を解除する。新しい AI 校正結果は従来どおり表示状態で始まる。ユーザマニュアルのメニュー説明も更新
- 2026-12-05: 「表示」－「参照オーバレイ表示」で参照オーバレイの表示/非表示を切り替えられるようにした（改修）。`PdfViewerViewModel.referenceOverlayVisible` を追加し、`AnnotationOverlayController` は非表示時に透過ウィンドウを生成せず、切替時に再構築する。非表示にしたときは参照オブジェクトの選択も解除する。参照PDFを読み込むと表示状態に戻す。テストは `ReferenceOverlayTest.referenceOverlayVisibilityCanBeToggled`
- 2026-12-05: AI校正の起動コード誤設定を事前検出するようにした（改修）。`ollama --model ...` のようにサブコマンド（`launch claude` など）を省略すると、アプリが末尾に付ける PDF パスが Ollama のサブコマンドとして解釈され `unknown command "...pdf" for "ollama"` で失敗する。また `ollama run <model>` は会話モデルを直接起動するため PDF を読めず、PDF パスがプロンプトとして渡されて会話文が返るだけで TSV が得られない。`AiReviewService.validateAgentCommand` が両方を実行前に検出して正しい形式（`ollama launch claude --model <モデル名>`）を案内し、異常終了時の診断メッセージにも同じ補足を付ける。設定ダイアログ・ユーザマニュアルにも注意書きを追加。テストは `AiReviewServiceCommandTest`（3件追加）
- 2026-12-05: 「赤入れ一覧」のタブを切り替えても「作成者で絞り込む」の入力を保持するようにした（改修）。`AnnotationListView.switchTab` は作成者コンボを「（すべて）」へ戻さず、表示中のタブの候補で `refreshAuthorChoices` をやり直す。入力した作成者名が新しいタブにも存在すればそのまま絞り込みが適用され、存在しなければ入力のみ保持される（検索OFFのときは絞り込みを解除したまま）
- 2026-12-05: ヘルプメニューに「ユーザマニュアル（β）」を追加（改修）。`UserManualView` が `docs/user-manual.md`（Markdown）をクラスパス上の `/docs/user-manual.md` から読み込み、見出し・段落・箇条書き・表・コードブロック・水平線・インライン太字／コードを簡易レンダリングして独立したポップアップウィンドウ（非モーダル）に表示する。開いたまま作業を続けられ、再度メニューを選ぶと既存ウィンドウを前面に出す。マニュアル本体は `docs/user-manual.md` の1ファイルで管理し、`pom.xml` の `<resources>` で `/docs/user-manual.md` として同梱する。回帰テストは `UserManualViewTest`（リソース同梱の確認）
- 2026-12-05: ヘルプメニューに「校正記号を表示（α）」を追加（改修）。`ProofreadingMarksView` が代表的な校正記号10項目（文字を取り換える／削除して詰める／削除して空ける／挿入／入れ替え／イタリック／下付き／上付き／改行／改行しない）を、赤字の記号を書き込んだ見本と例文付きで一覧表示する独立したポップアップウィンドウ（非モーダル）。開いたまま校正作業を続けられ、再度メニューを選ぶと既存ウィンドウを前面に出す。見本は JavaFX の図形・文字で描画し、スタイルは `app.css` の `proofreading-marks-*`
- 2026-12-05: 赤入れ一覧の「参照」タブで行右端の［反映］［×］ボタンが縦スクロールバーに隠れる問題を修正（改修）。`EntryCell` の中央本文列（メタ情報・本文・ノート）の最小幅を0にして縮小可能にし、セル右パディングを外すスタイル `annotation-list-cell` を追加した。行幅はセル幅-12のまま、右端のボタンが常に一覧内に収まるようにした
- 2026-12-05: 透過ウィンドウの不透明度を調整（改修）。非選択時はウィンドウ全体を15%（内容含む）、選択時はウィンドウ背景を30%にし、ウィンドウ内のオブジェクトは不透明度100%で表示する。参照オーバレイの選択時は設定色を `rgba(...,0.30)` のインライン背景に、AI校正レイヤの選択時は `rgba(255,255,255,0.30)` にして、`-fx-opacity` は 1.0 に戻す（`AnnotationOverlayController.buildOverlayWindow` / `app.css`）
- 2026-12-05: 参照オーバレイの透過ウィンドウ色を設定できるようにした（改修）。既定色を `#8066cc` とし、`AppPreferences.loadReferenceOverlayColor/saveReferenceOverlayColor`（キー `referenceOverlay.color`）で永続化する。設定ダイアログの「表示」タブに ColorPicker「参照オーバレイのウィンドウ色」を追加し、OK 後は `MainViewModel.refreshOverlayLayers` で透過ウィンドウを再構築して即時反映する。`AnnotationOverlayController.buildOverlayWindow` は参照側ウィンドウの背景色を設定値のインラインスタイルで上書きする（AI校正レイヤは既定の白背景のまま）
- 2026-12-05: フローティングパネルに「参照オーバレイ」ラベルを追加（改修）。`PdfViewerView` がページ移動・ズームの隣にラベルを置き、`PdfViewerViewModel.referenceOverlayVisibleProperty` に連動する。ON は黒、OFF はグレー（`floating-overlay-toggle` / `floating-overlay-toggle-off`）。クリックで表示/非表示をトグルし、メニューの［表示］－［参照オーバレイ］とも連動する。ラベルにフォーカスしてパネルの自動非表示を止める
- 2026-12-05: 参照オーバレイ・AI校正レイヤの透過ウィンドウの見た目を変更（改修）。両レイヤとも境界線をなくして白背景・角丸にし、タイトルバーと属性名（「テキスト」「手書き」など）を非表示にした。通常はウィンドウ全体を不透明度20%（内容・ボタン含む）で薄く表示し、選択状態のときだけ不透明度40%に上げて［反映］［×］ボタンを表示する。`AnnotationOverlayController.buildOverlayWindow` のヘッダを両レイヤとも選択時のみ表示し、`app.css` の `.reference-overlay-window` / `.ai-overlay-window` に共通の `-fx-opacity` と角丸を設定
- 2026-12-05: 「表示」メニューを整理（改修）。「赤入れ一覧」と「参照オーバレイ」の間に区切り線を追加し、メニュー内の「〇〇表示」という項目名から「表示」を外した（サムネイル / 分割 / 検索パネル / 作業一覧 / 赤入れ一覧 / 参照オーバレイ / AI校正レイヤ）。動作は従来どおり
- 2026-12-06: コメントのプロパティに「アイコン」種別を追加した（改修・Acrobat 互換）。新規 `CommentIcon` が PDF 標準の /Name 7種（コメント / キー / ノート / ヘルプ / 新規段落 / 段落 / 挿入）を保持し、`CommentAnnotation` が選択値をモデルとして持つ。`PdfAnnotationReader` は /Name を読み、`PdfAnnotationWriter.populateComment` は選択値の /Name を保存する（appearance は従来どおり生成しないため、Acrobat が標準アイコンを描画する）。`PropertiesDialog` の単一コメント表示では「アイコン」行をコンボボックスにして選択でき（`AnnotationViewModel.changeCommentIcon` で 1 Undo）、`CommentIconNode` の表示アイコンも選択種別に連動する。回帰テストは `CommentIconTest`（2件）/ `PropertiesDialogTest.commentRowsShowIconType` / `AnnotationRoundTripTest.commentIconTypeIsSavedToNameAndReloaded`・`acrobatCommentIconIsReadFromName`
- 2026-12-06: 「コメント」ツールボタンの右クリックでコメント設定ダイアログを表示するようにした（改修）。新規 `CommentSettingsDialog` が新規コメントの既定色とアイコン種別（`CommentIcon`）を編集し、OK 時に `ToolPanelViewModel.persistComment` が `AppPreferences.saveCommentSettings`（キー `comment.color` / `comment.icon`）で永続化する。`ToolPanelViewModel` は `CommentSettings` を保持し、`AnnotationOverlayController.createComment` が新規コメントへ既定色・アイコンを適用する（従来の共有色からコメント専用設定へ分離）。回帰テストは `ToolPanelViewModelTest.commentToolSettingsCanBeChanged`
- 2026-12-07: 赤入れ一覧の「×」閉じボタンを、「赤入れ一覧」タイトルと同じ行の右端へ移動した（改修）。`PanelHeader.titleRow(Label, Runnable)` を追加し、件数表示でバインド済みの `titleLabel` をそのままタイトル行へ置けるようにした。`AnnotationListView` のタブ表示ヘッダはタイトル行（タイトル＋右端の「×」）と、その下のタブ・アイコン行（タブ／作成者検索／ポップアップノート表示）の2段構成に変更
- 2026-12-07: 赤入れ一覧の「表示リンク」を追加した（改修）。作成者絞り込みのコンボボックスの右に鎖のアイコン（SVGPath）のトグルを置き、ON かつ絞り込み中のときは PDF ビューワに絞り込みヒットの annotation だけを表示する（OFF は全表示）。`MainViewModel` が `redlineViewLink`（`AppPreferences` キー `panel.redlineViewLink`）と、レイヤ別の表示対象集合（編集／参照／AI校正。null=全表示）を保持し、`AnnotationListView.updateViewLinkVisibility` が表示中タブの絞り込み行のメンバーを設定する。`AnnotationOverlayController` は集合の変更で annotation ノードの `visible` を更新し、参照・AI校正の透過ウィンドウもヒット行だけを構築する。非表示オブジェクトは当たり判定・投げ縄の対象からも除外する（`hitTestCandidates`）。回帰テストは `RedlineViewLinkTest`（2件）
- 2026-12-07: 赤入れ一覧の「作成者で絞り込み」「ポップアップノートを表示」アイコンを「×」閉じボタンの左へ移動した（改修）。タイトル行を「タイトル … 作成者検索／ポップアップノート表示／×」の並びにし、タブ行はタブのみの構成にした（`AnnotationListView` のタブ表示ヘッダ）
- 2026-12-10: 投げ縄ツールの右クリックを選択ツールと同じ挙動にした（改修）。原因は `handlePagePressed` が右クリックでも `annotations.deselectTextMemos()` を呼び、投げ縄で選択したテキストメモ（選択全体がテキストメモなら選択そのもの）をコンテキストメニュー発火前に解除していたこと。選択解除は左クリック時のみに限定した。さらに `handleContextMenuRequested` の投げ縄専用分岐を廃止し、選択ツールと同じ判定（複数選択中は選択全体の共通メニュー、バウンディングボックス内は対象オブジェクトのメニュー）に統合した。投げ縄で複数選択したオブジェクト（テキストメモを含む）を右クリックしても選択が維持され、`ContextMenuBuilder.buildForSelection` の共通メニューが表示される
- 2026-12-10: 通常検索・リンタ検索で、PDF上で語が行をまたいでいても一致するようにした（改修）。新規 `SearchText` が `TextLineLayout.lines` の読み順（2段組は段ごとに上から下）で文字を並べ直し、行端の空白と改行文字を取り除いた検索用文字列を作る。`PDFTextStripper` の抽出順は行ごとに左右段が交互になるため、そのまま連結すると左段の折り返し語の続きが右段の文字に分断されていた。`SearchText` は検索文字列の各文字→元の文字矩形（Glyph）の対応を保持し、ヒットの矩形・前後文脈は元の座標で算出する。検索語・リンタワード自身に含まれる改行は `TextMatcher.stripNewlines` で除去。回帰テストは `SearchText` を使う `SearchServiceTest.findsWordSplitAcrossLinesInTwoColumnLayout` / `LinterServiceTest.findsWordSplitAcrossLinesInTwoColumnLayout`（`TestPdfGenerator.generateSplitWordTwoColumnPdf` が左段行末「Open」＋次行頭「AI」、右段並走のPDFを生成）と、`TextMatcherTest`（5件）/ `SearchServiceTest.searchWordContainingNewlineAlsoMatches` / `LinterServiceTest.linterWordContainingNewlineAlsoMatches`
- 2026-12-10: 行をまたぐ検索ヒットのハイライト範囲を修正（改修）。`SearchHit` に `segments`（行ごとの表示空間矩形）を追加し、外接矩形 `bounds` はスクロール・ジャンプ用に維持した。`SearchText.boundsByLine` が一致区間を読み順の行単位に分割して矩形を返し、`SearchService` / `LinterService` が `SearchHit` に渡す。`AnnotationOverlayController.hitRects` が segments ごとに矩形を描き、リンタの高さ拡大・色も各矩形へ適用する。`user_test/E.pdf` の「システム」で、行末「シ」と次行頭「ステム」がそれぞれの行の文字範囲だけハイライトされることを確認。回帰テストは `SearchTextTest.hitBoundsAreSplitByLine` と、2段組テストの `getSegments().size() == 2` 検証
- 2026-12-10: Text Select のコンテキストメニュー機能で、選択文字列の改行を取り除いて扱うようにした（改修）。`TextNormalizer.removeNewlines`（CR/LF・U+2028/U+2029）を追加し、`TextMatcher.stripNewlines` はこれに委譲する。`ContextMenuBuilder.actionText(selection)` が改行除去後の文字列を返し、［リンタワード追加］（従来は改行を空白へ置換）と［ウェブ検索］がこれを使う。トルツメ・ハイライトは選択矩形（lineRects）を使うため変更なし。回帰テストは `TextNormalizerTest.removeNewlinesDeletesCrLfAndUnicodeSeparators` / `ContextMenuSelectionTextTest`（3件）
- 2026-12-10: テキスト選択メニューの［リンタワード追加］を、リンタ検索ON中は即座に再検索するようにした（改修）。`AnnotationOverlayController.addLinterWordAndRefresh` が `MainViewModel.addLinterWord` の後に `SearchViewModel.isLinterOn()` を確認し、ON なら `SearchViewModel.lint(mainVm.getLinterWords())` を実行する。従来は `SearchPanelView.addWord` だけが再検索しており、コンテキストメニュー経由では OFF/ON を切り替えるまで新しいワードがハイライトされなかった
- 2026-12-10: Text Select のコンテキストメニューに［コピー］を追加した（改修）。`ContextMenuBuilder.buildSelection` が先頭に「コピー」を置き（区切り線の後は従来の4項目）、選択文字列を `ClipboardContent.putString` → `Clipboard.getSystemClipboard().setContent` で OS のクリップボードへコピーする。コピー文字列は他のメニュー機能と同様に `actionText(selection)`（改行除去後）を使う
- 2026-12-10: 赤入れ一覧に「色で検索」を追加した（改修）。ヘッダの虫眼鏡（作成者検索）の左に三色丸のトグルを置き、ON で作成者検索と排他的に色検索コンボボックス（`MenuButton` + `CustomMenuItem(CheckBox)`、`setHideOnClick(false)` で複数選択可）を表示する。表示中のタブの `rows` の全メンバーから色を収集し、8bit RGB（`#RRGGBB`）で重複をまとめて色見本＋キーを並べる。選択色は `selectedColorKeys` に保持し、`applyFilters` が作成者条件と色条件（グループは全メンバーのいずれか）を組み合わせて `filtered` の predicate を更新する。`updateViewLinkVisibility` は `isFilterActive`（作成者 or 色）で動作し、表示リンクONなら色で絞り込んだ項目だけを PDF ビューワに表示する。作成者検索と色検索のトグルは互いを OFF にし、行（`authorFilterRow`）は片方がONのときだけ表示、各コンボボックスは担当モードのときだけ visible/managed にする。色コンボボックスのスタイルは `app.css` の `.annotation-color-combo` ほか
- 2026-12-10: Ctrl+ホイールの連続ズームで画面が揺れる問題を修正（改修）。原因は (1) アニメーション中にホイールイベントが来るたび `captureZoomAnchor` でアンカーを取り直していたこと（直前フレームでズームだけ進みスクロール補正が次フレームのため、中間状態のアンカーを拾って補正基準がずれる）、(2) スクロール補正を次フレーム先頭（前フレームのズームに対する補正）に行っていたため、毎フレーム1フレーム分のズーム差分だけアンカーがずれていたこと、(3) さらに `ScrollPane` の hvalue をスクロールバー再レイアウト前に設定しても、レイアウト時にコンテンツ寸法の変化に合わせて値が上書き（正規化）され、設定したスクロール位置が保持されなかったこと。`PdfViewerView` は連続ホイール中（`smoothZoomTimerRunning`）は最初のアンカーを維持し、`handleSmoothZoomFrame` で `vm.setZoom` 直後に `scrollPane.layout()` でレイアウトを確定させてから `applyZoomAnchorNow` を呼ぶ。これにより高倍率（200%以上）でもアンカー位置のずれは1px未満になった（計測用ハーネスで 200%→400% の連続拡大時 maxJitter 約0.9px）。レイアウト確定後の `pendingZoomAnchor` 補正はスクロールバー幅などの微調整として残す
- 2026-12-10: PDFのない余白のクリックでアノテーション選択を解除するようにした（改修）。`PdfViewerView.installBackgroundPan` で、PRIMARY 押下時に `isEmptyArea(e)`（target から scrollPane までに `PageNode`/`ScrollBar` が無い）なら `emptyAreaPressed` を立て、解放時に移動量が `EMPTY_AREA_CLICK_TOLERANCE`（4px）以下なら `MainViewModel.getAnnotations().select(null,null)` と `clearOverlaySelections()` を呼ぶ。ドラッグ（パン）時は `emptyAreaDragged` を立てて解除しない。`canStartPan` は共通の `isEmptyArea` を使うよう整理
- 2026-12-10: Text Select の本文ドラッグ選択で、ノンブル・フッター・ランニングヘッダーを無視するようにした（改修）。新規 `HeaderFooterFilter` が `TextLineLayout` の行をY順に並べ直して視覚行にまとめ、通常行間の1.5倍以上（最低4pt）の切れ目でブロックに分割する。文字数が最多のブロックを本文とし、上端6%以内のブロックをヘッダー、下端90%より下にある**文字数の少ない**ブロック（本文ブロックの5%以下・最低16文字）をフッターとして除外する。下端でも文字数の多い本文ブロック（章の続き）や脚注・図表キャプション・記事タイトルは残す。`TextSelectionViewModel.applyRange` が `bodyGlyphs` を使ってドラッグ/Shift選択を行い、ページ・抽出結果・表示高さ単位でフィルタ結果をキャッシュする。単語・行のダブル/トリプルクリックは従来どおり全文を対象にする。Q-再校.pdf / A.pdf / 3F.pdf で本文→下端の選択がページ番号・奥付を含まず、本文→上端の選択がランニングヘッダーを含まないことを確認。回帰テストは `HeaderFooterFilterTest`（3件）
- 2026-12-11: テキストメモのインライン編集から鎖線の入力枠を廃止し、PDF上の描画状態のまま編集できるようにした（改修）。テキストツールの作成直後と Select ツールのダブルクリック編集で `TextMemoNode.createEditor` を共用し、同じ TextArea（フォント・文字色・折り返し）を使う。編集中は塗りつぶし・境界線を表示したままモデル本文の Text / appearance 画像を隠し、選択状態を示す矩形と入力カーソルだけを表示する。`editFrame`（`.memo-edit-frame`）を削除し、`.memo-editor` は内部のスクロールペイン・余白を透明／0、スクロールバーを非表示にした。また、回転なしの本文は**枠の中心**に描画するようにし（本文ブロックの最長行幅と折り返し後の高さから中央に配置）、編集中のエディタも本文ブロックの実寸に合わせた左・上下の余白で本文を中心に置く（`centerEditorText`。右余白は取らず、余白による意図しない折り返しを防ぐ）。確定時の枠の自動調整は**枠の中心を固定**して伸縮し、本文の中心位置が動かないようにした（`autoFittedBounds` / `maxWrapLength` を中心基準に変更）。さらに、テキストメモ選択時の四隅ハンドルを点線の選択矩形の外側（1pt 間隔）へ配置した。ハンドルを `content` からノード直下へ移して `content.getLayoutBounds()` に含めないようにし、点線矩形がハンドルに引っ張られて広がらないようにした。`AnnotationNode.selectionMargin()` / `selectionBounds()` を追加し、TextMemoNode は選択矩形・ハンドルの基準を**モデルの表示矩形（枠）**にして、四隅のドラッグで枠サイズを変更できるようにした。ハンドルは枠の角より外側にあるため、押下位置と角の差（`AnnotationOverlayController.resizeGrabOffset` / `TextMemoNode.editResizeOffset`）を保持し、ドラッグ開始時に枠が跳ばないようにした。また、ダブルクリックで編集を開始してもハンドル・点線矩形の位置が変わらないよう、`startEdit` で選択時の `selectionBounds()` を `frozenSelectionBounds` に保存し、編集中はその基準を使う（拡縮開始時に解除して新しい枠へ追従）。枠の自動調整は「テキストツールで新規作成し、かつ編集中に拡縮ハンドルを触っていない」場合だけに限定した。`handlesTouched` をハンドルのプレスで立て、`fittedBoundsOnCommit(memo, newText, newDraft, handlesTouched, maxWrap)` が条件を判定する。選択ツールのダブルクリック編集（newDraft=false）や、ハンドルでサイズを調整した場合は自動調整せず、ユーザーが決めた枠を維持する。回帰テストは `TextMemoNodeAppearanceTest` / `TextMemoAutoFitTest`（`autoFitOnlyForNewDraftWithoutHandleTouch` を含む）/ `TextMemoNodePositionTest`（3件）
- 2026-12-11: Text Select の本文選択を拡張し、ノンブル・フッター・ランニングヘッダーに加えてコラム・タイトルカット・図・リスト・キャプションなども選択対象から除外するようにした（改修）。`HeaderFooterFilter` を `BodyTextFilter` に置き換え、ページ内で最も多い文字サイズ（0.5pt 単位・同数なら小さい方）を本文サイズとし、0.9〜1.45 倍の行を候補にする。番号付き要素は「図1　タイトル」「表2：…」「Figure 3: …」のように番号直後が空白・コロンのものだけキャプションとして除き、「図3は…」「（図3）」のような本文参照は残す。候補行を段（`TextLineLayout.Line.column()`）ごとに行間が本文サイズの3倍以内でつなぎ、最大の塊の20%以上の文字数を持つ塊を本文とする（狭いコラムを除外）。同じ行内で大きく離れた小さい注記・図中文字は横方向のまとまりごとの文字サイズで除外し、上付き文字など本文に隣接する小さい文字は残す。`TextSelectionViewModel` はドラッグ/Shift選択で、選択範囲に本文が含まれる場合だけ本文文字へフィルタし、本文が含まれない場合は従来どおり選択する。ダブル/トリプルクリックも対象が本文なら本文だけ、本文外なら従来どおり選択する。回帰テストは `BodyTextFilterTest`（4件）と `TextSelectionViewModelTest.dragFromTitleIntoBodySelectsOnlyBody` / `tripleClickOnTitleStillSelectsTitle`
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
              AnnotationListView（赤入れ一覧・作業一覧で共用）, PageZoomIndicatorView,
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
- スキャンPDF（文字数0ページ）は Text Select 不可（ダイアログ無し）
- 未対応annotation 14種（Link/Popup/FileAttachment/Polygon/Polyline/Stamp/Caret/Underline/Squiggly/Widget/Movie/Sound/Screen/RichMedia）: 表示のみ・選択不可・削除不可・保存時温存。appearance 持ちは一時ページ経由でラスタライズ表示、無しは破線枠+Subtypeラベル（StrikeOut は対応型になったため対象外・改修）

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
