package com.ppap2.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 複数のコマンドを1つのUndo単位にまとめるコンポジット。
 * undo は逆順に実行する。
 */
public final class CompositeCommand implements UndoableCommand {

    private final String description;
    private final List<UndoableCommand> commands;

    public CompositeCommand(String description, List<UndoableCommand> commands) {
        this.description = description;
        this.commands = new ArrayList<>(commands);
    }

    @Override
    public void execute() {
        for (UndoableCommand c : commands) {
            c.execute();
        }
    }

    @Override
    public void undo() {
        List<UndoableCommand> reversed = new ArrayList<>(commands);
        Collections.reverse(reversed);
        for (UndoableCommand c : reversed) {
            c.undo();
        }
    }

    @Override
    public String getDescription() {
        return description;
    }

    /** 構成するコマンド（作業一覧の削除追跡用・改修）。 */
    public List<UndoableCommand> getCommands() {
        return List.copyOf(commands);
    }
}
