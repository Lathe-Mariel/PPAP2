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
