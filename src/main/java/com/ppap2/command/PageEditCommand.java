package com.ppap2.command;

/**
 * ページ構造を変更するコマンドのマーカー（仕様21: 挿入/削除/回転/複製/並べ替え/結合/分割/他PDF挿入）。
 *
 * <p>MainViewModel がコマンド実行後にページ数・サムネイル・レイアウトの
 * 再構築を行うための判別に使用する。</p>
 */
public interface PageEditCommand extends UndoableCommand {
}
