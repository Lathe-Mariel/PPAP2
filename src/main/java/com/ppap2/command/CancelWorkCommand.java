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

package com.ppap2.command;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * 作業一覧の「取り消し」を表すコマンド（改修）。
 *
 * <ul>
 *   <li>{@link Mode#DELETE}: 作業で生成されたオブジェクトを削除する</li>
 *   <li>{@link Mode#REVERT}: 既存オブジェクトを作業前のスナップショットへ戻す
 *       （モデルを作業前の複製と差し替える）</li>
 *   <li>{@link Mode#RESTORE}: 削除されたオブジェクトを元の位置へ戻す</li>
 * </ul>
 *
 * <p>いずれも Undo/Redo 可能。REVERT の undo は差し替え前のモデルを元の位置へ
 * 戻すため、既存の Undo 履歴（差し替え前のモデルを参照するコマンド）と整合する。</p>
 */
public final class CancelWorkCommand implements UndoableCommand {

    public enum Mode {
        DELETE,
        REVERT,
        RESTORE
    }

    private final Mode mode;
    private final PdfPage page;
    /** DELETE/REVERT: 現在のオブジェクト。RESTORE: 削除されたオブジェクト。 */
    private final PdfAnnotationObject target;
    /** REVERT: 作業前の状態を保持する複製。 */
    private final PdfAnnotationObject snapshot;
    /** RESTORE: 削除前の挿入位置。 */
    private final int restorePosition;

    /** execute 時の対象位置（undo 用）。 */
    private int position = -1;
    /** REVERT で差し替えたモデル（undo で取り除く）。 */
    private PdfAnnotationObject restored;

    private CancelWorkCommand(Mode mode, PdfPage page, PdfAnnotationObject target,
            PdfAnnotationObject snapshot, int restorePosition) {
        this.mode = mode;
        this.page = page;
        this.target = target;
        this.snapshot = snapshot;
        this.restorePosition = restorePosition;
    }

    /** 作業で生成されたオブジェクトを削除する。 */
    public static CancelWorkCommand delete(PdfPage page, PdfAnnotationObject target) {
        return new CancelWorkCommand(Mode.DELETE, page, target, null, -1);
    }

    /** 既存オブジェクトを作業前の状態（スナップショット）へ戻す。 */
    public static CancelWorkCommand revert(PdfPage page, PdfAnnotationObject target,
            PdfAnnotationObject snapshot) {
        return new CancelWorkCommand(Mode.REVERT, page, target, snapshot, -1);
    }

    /** 削除されたオブジェクトを元の位置へ戻す。 */
    public static CancelWorkCommand restore(PdfPage page, PdfAnnotationObject target,
            int position) {
        return new CancelWorkCommand(Mode.RESTORE, page, target, null, position);
    }

    @Override
    public void execute() {
        switch (mode) {
            case DELETE -> {
                position = page.getAnnotations().indexOf(target);
                page.getAnnotations().remove(target);
            }
            case REVERT -> {
                position = page.getAnnotations().indexOf(target);
                if (position < 0 || snapshot == null) {
                    restored = null;
                    return;
                }
                PdfAnnotationObject copy = snapshot.copy();
                if (copy == null) {
                    restored = null;
                    return;
                }
                // グループ所属と元の PDAnnotation（保存対象の同一性）を引き継ぐ
                copy.setGroupId(target.getGroupId().orElse(null));
                target.getOriginal().ifPresent(copy::setOriginal);
                restored = copy;
                page.getAnnotations().set(position, copy);
            }
            case RESTORE -> {
                position = restorePosition;
                if (position < 0 || position > page.getAnnotations().size()) {
                    position = page.getAnnotations().size();
                }
                page.getAnnotations().add(position, target);
            }
            default -> throw new IllegalStateException("unknown mode: " + mode);
        }
    }

    @Override
    public void undo() {
        switch (mode) {
            case DELETE -> {
                if (position >= 0 && position <= page.getAnnotations().size()) {
                    page.getAnnotations().add(position, target);
                } else {
                    page.getAnnotations().add(target);
                }
            }
            case REVERT -> {
                if (restored != null && page.getAnnotations().contains(restored)) {
                    page.getAnnotations().set(page.getAnnotations().indexOf(restored), target);
                }
            }
            case RESTORE -> page.getAnnotations().remove(target);
            default -> throw new IllegalStateException("unknown mode: " + mode);
        }
    }

    @Override
    public String getDescription() {
        return "作業の取り消し";
    }

    public Mode getMode() {
        return mode;
    }

    /** REVERT で差し替えたモデル（execute 後・未 undo のときのみ存在）。 */
    public PdfAnnotationObject getRestored() {
        return restored;
    }

    public PdfAnnotationObject getTarget() {
        return target;
    }

    /** REVERT の作業前スナップショット（呼び出し側で再利用するため・改修）。 */
    public PdfAnnotationObject getSnapshot() {
        return snapshot;
    }

    /** 対象ページ。 */
    public PdfPage getPage() {
        return page;
    }

    /** execute 時の対象位置（RESTORE の復元位置・undo 時の再登録用）。 */
    public int getPosition() {
        return position;
    }
}
