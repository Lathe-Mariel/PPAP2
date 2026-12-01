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

package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * 保存失敗時のエラーダイアログ文面の検証（改修）。
 *
 * <p>上書き保存で他のアプリがファイルを開いている場合（Windows のアクセス拒否・
 * 共有違反）に、その旨を案内するメッセージになることを確認する。</p>
 */
class MainViewModelSaveErrorTest {

    private static final Path FILE = Path.of("C:/work/校正.pdf");

    @Test
    void accessDeniedMentionsAnotherApplication() {
        String message = MainViewModel.saveErrorMessage(FILE,
                new AccessDeniedException(FILE.toString()));
        assertTrue(message.contains("校正.pdf"), message);
        assertTrue(message.contains("他のアプリ"), message);
        assertTrue(message.contains("閉じてから"), message);
        assertTrue(message.contains("別の名前で保存"), message);
    }

    @Test
    void fileSystemExceptionIncludesOsReason() {
        String message = MainViewModel.saveErrorMessage(FILE,
                new FileSystemException(FILE.toString(), null,
                        "The process cannot access the file"));
        assertTrue(message.contains("他のアプリ"), message);
        assertTrue(message.contains("閉じてから"), message);
        assertTrue(message.contains("The process cannot access the file"), message);
    }

    @Test
    void genericIoExceptionIsReported() {
        String message = MainViewModel.saveErrorMessage(FILE,
                new IOException("ディスクがいっぱいです"));
        assertTrue(message.contains("保存中にエラーが発生しました"), message);
        assertTrue(message.contains("ディスクがいっぱいです"), message);
    }

    @Test
    void nullFileFallsBackToGenericName() {
        String message = MainViewModel.saveErrorMessage(null,
                new IOException("失敗"));
        assertTrue(message.contains("「PDF」"), message);
    }
}
