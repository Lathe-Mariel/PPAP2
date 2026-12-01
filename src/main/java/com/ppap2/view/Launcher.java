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

package com.ppap2.view;

/**
 * Fat JAR（実行可能 JAR）用のエントリポイント。
 *
 * <p>Main-Class を {@link javafx.application.Application} のサブクラスにすると、
 * JavaFX はモジュールパス上に JavaFX があることを要求し、
 * 「JavaFX runtime components are missing」で起動に失敗する。
 * Application を継承しないこのクラスを Main-Class にして、classpath 上の
 * JavaFX（Fat JAR に同梱）を利用して起動する。</p>
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        App.main(args);
    }
}
