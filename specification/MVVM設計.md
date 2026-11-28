# ViewModel設計（確定版）
## 設計方針
本システムは MVVM を採用する。

| 1     `View`2     `  ↓ `3     `ViewModel`4     `  ↓ `5     `UndoManager`6     `  ↓ `7     `Command`8     `  ↓ `9     `Model` |
| --- |
### 原則
ViewModel は Model を直接変更しない。

必ず

| 1     `UndoManager.``execute``(command);` |
| --- |
経由で Model を変更する。

# ViewModel構成


| 1     `MainViewModel`2     `│`3     `├─ PdfViewerViewModel`4     `├─ ThumbnailViewModel`5     `├─ ToolPanelViewModel`6     `├─ SearchViewModel`7     `├─ AnnotationViewModel`8     `│    ├─ CommentViewModel`9     `│    ├─ TextMemoViewModel`10     `│    ├─ HighlightViewModel`11     `│    ├─ InkViewModel`12     `│    ├─ ShapeViewModel`13     `│`14     `├─ PageEditorViewModel`15     `└─ UndoRedoViewModel` |
| --- |
# MainViewModel
アプリケーション全体を統括する。
## 責務
- PDF読込

- PDF保存

- ViewModel初期化

- ViewModel間連携

## 管理対象


| 1     `PdfViewerViewModel`2     `ThumbnailViewModel`3     `ToolPanelViewModel`4     `SearchViewModel`5     `AnnotationViewModel`6     `PageEditorViewModel`7     `UndoRedoViewModel` |
| --- |
# PdfViewerViewModel
PDF Viewer状態を管理する。
## 責務
- PDF表示

- ページ移動

- ズーム

- スクロール

- 分割表示

- ミラー表示

## 保持状態


| 1     `ObjectProperty``<``PdfDocument`` >  ``document;`2     3     `BooleanProperty``   ``splitMode;`4     5     `BooleanProperty``   ``mirrorMode;` |
| --- |
## ViewerState
上下ビューの状態を表す。

| 1     `class``   ``ViewerState``  { `2     3     `    IntegerProperty``   ``page;`4     5     `    DoubleProperty``   ``zoom;`6     7     `    DoubleProperty``   ``scrollPosition;`8     `}` |
| --- |
## 保持


| 1     `ViewerState``   ``viewA;`2     3     `ViewerState``   ``viewB;` |
| --- |
# ThumbnailViewModel
サムネイル一覧を管理する。

## 責務
- サムネイル生成

- サムネイル選択

- ページ移動

## 保持


| 1     `ObservableList``<``PageThumbnail``>` |
| --- |
# ToolPanelViewModel
現在選択中のツールを管理する。

## ToolType


| 1     `enum``   ``ToolType``  { `2     3     `    SELECT,`4     5     `    TEXT_SELECT,`6     7     `    PEN,`8     9     `    HIGHLIGHT,`10     11     `    COMMENT,`14     15     `    TEXT_MEMO,`16     17     `    CORRECTION`18     `}` |
| --- |
## 保持


| 1     `ObjectProperty``<``ToolType``>` |
| --- |
# SearchViewModel
検索機能を管理する。

## 責務
### 通常検索
- 全文検索

- 前候補

- 次候補
### リンタ検索
- ワード管理

- ハイライト管理

## 保持


| 1     `StringProperty``   ``searchWord;`2     3     `ObservableList``<``LinterWord`` >  ``linterWords;` |
| --- |
## オプション


| 1     `BooleanProperty``   ``caseSensitive;`2     3     `BooleanProperty``   ``widthSensitive;` |
| --- |
## 操作


| 1     `search``()`2     3     `next``()`4     5     `previous``()`6     7     `addWord``()`8     9     `removeWord``()`10     11     `lint``()` |
| --- |
# AnnotationViewModel
Annotation系 ViewModel の管理ハブ。

## 管理対象


| 1     `CommentViewModel`2     3     `TextMemoViewModel`4     5     `HighlightViewModel`6     7     `InkViewModel`8     9     `ShapeViewModel` |
| --- |
# CommentViewModel
対象

| 1     `Subtype = Text` |
| --- |
## 責務
- コメント作成

- コメント編集

- コメント削除

- コメント一覧

- コメントジャンプ

## 保持


| 1     `ObservableList``<``CommentAnnotation``>` |
| --- |
# TextMemoViewModel
対象

| 1     `Subtype = FreeText` |
| --- |

## 責務
- テキストメモ作成

- 編集

- 削除

- 移動

- 色変更

- フォント変更

## 保持


| 1     `ObservableList``<``TextMemoAnnotation``>` |
| --- |
# HighlightViewModel
対象

| 1     `Subtype = Highlight` |
| --- |
## 責務
- 追加

- 削除

- 色変更

## 保持


| 1     `ObservableList``<``HighlightAnnotation``>` |
| --- |
# InkViewModel
対象

| 1     `Subtype = Ink` |
| --- |
## 責務
- 手書き描画


- 色変更

- 線幅変更

## 保持


| 1     `ObservableList``<``InkAnnotation``>` |
| --- |
# ShapeViewModel
対象

| 1     `Subtype = Line`2     `Square`3     `Circle` |
| --- |
## 責務
- 作成

- 編集

- 移動

- 色変更

- 削除

## 保持


| 1     `ObservableList``<``ShapeAnnotation``>` |
| --- |
# PageEditorViewModel
ページ編集機能を管理する。

## 責務
- ページ挿入

- ページ削除

- ページ回転

- ページ複製

- ページ並べ替え

- PDF結合

- PDF分割

- 他PDF挿入

## 主な操作


| 1     `insertPages``()`2     3     `deletePages``()`4     5     `rotatePages``()`6     7     `mergePdf``()`8     9     `splitPdf``()` |
| --- |
# UndoRedoViewModel
Undo/Redo UIを管理する。

## 保持


| 1     `BooleanProperty``   ``canUndo;`2     3     `BooleanProperty``   ``canRedo;`4     5     `StringProperty``   ``undoText;`6     7     `StringProperty``   ``redoText;` |
| --- |
## 表示例


| 1     `Undo(トルツメ追加)`2     3     `Redo(コメント移動)` |
| --- |
# Modelとの関係


| 1     `View`2     `  ↓ `3     `ViewModel`4     `  ↓ `5     `UndoManager`6     `  ↓ `7     `Command`8     `  ↓ `9     `Model` |
| --- |
ViewModelは直接Modelを変更しない。

# AnnotationViewModel分割のメリット


| ViewModel | 担当Subtype |
| --- | --- |
| CommentViewModel | Text |
| TextMemoViewModel | FreeText |
| HighlightViewModel | Highlight |
| InkViewModel | Ink |
| ShapeViewModel | Line / Square / Circle |
# 今後の拡張性
この構成であれば将来的に

| 1     `OcrViewModel`2     3     `AiReviewViewModel`4     5     `ExportViewModel`6     7     `PrintViewModel` |
| --- |
などを独立して追加できる。

また Annotation 系処理が肥大化しないため、長期保守に耐えられる構造となる。
