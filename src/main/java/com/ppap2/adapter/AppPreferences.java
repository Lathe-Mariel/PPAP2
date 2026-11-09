package com.ppap2.adapter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

import com.ppap2.model.LinterWord;

/**
 * アプリケーション設定（最近のファイル・リンタワード）の永続化。
 * java.util.prefs.Preferences（Windowsレジストリ）を利用する。
 */
public final class AppPreferences {

    private static final Preferences PREFS = Preferences.userNodeForPackage(AppPreferences.class);
    private static final String KEY_RECENT = "recent.file.";
    private static final String KEY_RECENT_COUNT = "recent.count";
    private static final int MAX_RECENT = 10;
    private static final String KEY_LINTER = "linter.word.";
    private static final String KEY_LINTER_COUNT = "linter.count";
    private static final int MAX_LINTER = 20;

    private AppPreferences() {
    }

    /** 最近開いたファイル一覧（新しい順、存在するファイルのみ）。 */
    public static List<Path> loadRecentFiles() {
        int count = PREFS.getInt(KEY_RECENT_COUNT, 0);
        List<Path> result = new ArrayList<>();
        for (int i = 0; i < count && result.size() < MAX_RECENT; i++) {
            String value = PREFS.get(KEY_RECENT + i, null);
            if (value == null) {
                continue;
            }
            try {
                Path p = Path.of(value);
                if (Files.exists(p)) {
                    result.add(p);
                }
            } catch (Exception ignore) {
                // 不正なパスは読み飛ばす
            }
        }
        return result;
    }

    /** 最近開いたファイルの先頭に追加する。 */
    public static void addRecentFile(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        List<Path> current = new ArrayList<>(loadRecentFiles());
        current.remove(abs);
        current.add(0, abs);
        saveRecentList(current);
    }

    /** 最近開いたファイルから削除する（ファイル消滅時に呼び出し）。 */
    public static void removeRecentFile(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        List<Path> current = new ArrayList<>(loadRecentFiles());
        if (current.remove(abs)) {
            saveRecentList(current);
        }
    }

    private static void saveRecentList(List<Path> files) {
        List<Path> trimmed = files.size() > MAX_RECENT
                ? new ArrayList<>(files.subList(0, MAX_RECENT))
                : files;
        for (int i = 0; i < MAX_RECENT; i++) {
            PREFS.remove(KEY_RECENT + i);
        }
        for (int i = 0; i < trimmed.size(); i++) {
            PREFS.put(KEY_RECENT + i, trimmed.get(i).toString());
        }
        PREFS.putInt(KEY_RECENT_COUNT, trimmed.size());
    }

    // ---------------------------------------------------------- linter words

    /** ワードごとのハイライト色（ワード文字列→"#rrggbb"）。 */
    private static final String KEY_LINTER_COLOR = "linter.color.";

    /** リンタワード一覧（仕様16: 最大20件。ワードごとの色も永続化する）。 */
    public static List<LinterWord> loadLinterWords() {
        int count = PREFS.getInt(KEY_LINTER_COUNT, 0);
        List<LinterWord> result = new ArrayList<>();
        for (int i = 0; i < count && result.size() < MAX_LINTER; i++) {
            String value = PREFS.get(KEY_LINTER + i, null);
            if (value != null && !value.isBlank()) {
                result.add(new LinterWord(value, loadColor(value)));
            }
        }
        return result;
    }

    /** ワードのハイライト色（未設定時は既定色）。 */
    private static javafx.scene.paint.Color loadColor(String word) {
        String hex = PREFS.get(KEY_LINTER_COLOR + word, null);
        if (hex == null) {
            return null;
        }
        try {
            return javafx.scene.paint.Color.web(hex);
        } catch (IllegalArgumentException ignore) {
            return null;
        }
    }

    /** ワードのハイライト色を変更する（仕様16: ワードごとに色設定可能）。 */
    public static void setLinterWordColor(String word, javafx.scene.paint.Color color) {
        if (word == null || word.isBlank() || color == null) {
            return;
        }
        PREFS.put(KEY_LINTER_COLOR + word, colorToHex(color));
    }

    private static String colorToHex(javafx.scene.paint.Color color) {
        return String.format("#%02x%02x%02x",
                (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255),
                (int) Math.round(color.getBlue() * 255));
    }

    /** リンタワードを追加する（重複・上限超過は切り詰め、最大20件）。 */
    public static void addLinterWord(String word) {
        if (word == null || word.isBlank()) {
            return;
        }
        List<LinterWord> current = new ArrayList<>(loadLinterWords());
        if (current.stream().anyMatch(w -> w.getWord().equals(word))) {
            return;
        }
        current.add(0, new LinterWord(word, null));
        saveLinterWords(current);
    }

    /** リンタワードを削除する。 */
    public static void removeLinterWord(String word) {
        List<LinterWord> current = new ArrayList<>(loadLinterWords());
        if (current.removeIf(w -> w.getWord().equals(word))) {
            saveLinterWords(current);
        }
    }

    private static void saveLinterWords(List<LinterWord> words) {
        List<String> trimmed = new ArrayList<>();
        for (LinterWord w : words) {
            if (w.isValid() && !trimmed.contains(w.getWord())) {
                trimmed.add(w.getWord());
            }
            if (trimmed.size() >= MAX_LINTER) {
                break;
            }
        }
        for (int i = 0; i < MAX_LINTER; i++) {
            PREFS.remove(KEY_LINTER + i);
        }
        for (int i = 0; i < trimmed.size(); i++) {
            PREFS.put(KEY_LINTER + i, trimmed.get(i));
        }
        PREFS.putInt(KEY_LINTER_COUNT, trimmed.size());
    }
}
