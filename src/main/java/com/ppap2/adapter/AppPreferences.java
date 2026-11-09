package com.ppap2.adapter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * アプリケーション設定（最近のファイル）の永続化。
 * java.util.prefs.Preferences（Windowsレジストリ）を利用する。
 *
 * <p>リンタワードは仕様上セッション内のみで扱い、永続化しない。</p>
 */
public final class AppPreferences {

    private static final Preferences PREFS = Preferences.userNodeForPackage(AppPreferences.class);
    private static final String KEY_RECENT = "recent.file.";
    private static final String KEY_RECENT_COUNT = "recent.count";
    private static final int MAX_RECENT = 10;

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
}
