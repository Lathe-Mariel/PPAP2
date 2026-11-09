package com.ppap2.model;

/** コメントの処理状態。 */
public enum CommentStatus {

    /** 未処理 */
    OPEN("未処理"),
    /** 対応済み */
    RESOLVED("対応済み");

    private final String label;

    CommentStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** PDF内カスタムキー（/PPAP2Status）に保存する値。 */
    public String getStoredName() {
        return name();
    }

    public static CommentStatus fromStoredName(String name) {
        if (name != null) {
            for (CommentStatus s : values()) {
                if (s.name().equals(name)) {
                    return s;
                }
            }
        }
        return OPEN;
    }
}
