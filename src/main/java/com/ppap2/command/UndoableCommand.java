package com.ppap2.command;

/**
 * Undo可能な操作を表すコマンド（Command Pattern）。
 * ViewModel は UndoManager.execute() 経由でのみ Model を変更する。
 */
public interface UndoableCommand {

    /** 操作を実行する。 */
    void execute();

    /** 操作を取り消す。 */
    void undo();

    /** 操作の説明（Undo/Redo UI表示用）。 */
    String getDescription();
}
