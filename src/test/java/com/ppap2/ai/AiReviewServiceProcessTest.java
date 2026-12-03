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

package com.ppap2.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.testutil.TestPdfGenerator;

/**
 * AIエージェントの起動コード実行（シェル・標準出力・終了コード）のテスト（改修）。
 * Windows の {@code cmd.exe} を前提とする。
 */
class AiReviewServiceProcessTest {

    @TempDir
    Path tempDir;

    @Test
    void runsCommandAndParsesStdout() throws Exception {
        assumeWindows();
        Path pdf = Files.createFile(tempDir.resolve("dummy.pdf"));
        AiAgent agent = new AiAgent("test", "echo 1\t0\t0\t10\t10\tok");
        try (AiReviewService service = new AiReviewService()) {
            AiReviewResult result = service.review(agent, pdf, 1)
                    .get(30, TimeUnit.SECONDS);
            assertEquals(1, result.size());
            assertEquals(0, result.items().get(0).pageIndex());
            assertTrue(result.items().get(0).message().startsWith("ok"));
            // 起動コマンドに {pdf} が無くても PDF のパスが自動で渡される
            assertTrue(result.items().get(0).message().contains("dummy.pdf"),
                    result.items().get(0).message());
        }
    }

    @Test
    void readsResultFileWrittenByAgent() throws Exception {
        assumeWindows();
        Path pdf = Files.createFile(tempDir.resolve("dummy.pdf"));
        // 標準出力ではなく、アプリが用意した結果ファイルへ出力する
        AiAgent agent = new AiAgent("test",
                "echo 1	0	0	10	10	fromfile> \"%PPAP2_RESULT_FILE%\" & rem {pdf}");
        try (AiReviewService service = new AiReviewService()) {
            AiReviewResult result = service.review(agent, pdf, 1)
                    .get(30, TimeUnit.SECONDS);
            assertEquals(1, result.size());
            assertEquals("fromfile", result.items().get(0).message());
        }
    }

    @Test
    void rendersPageImagesWhenAgentRequestsThem() throws Exception {
        assumeWindows();
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("images.pdf"), 1);
        // 画像が生成されていなければ異常終了し、生成されていれば画像ディレクトリを
        // 結果メッセージとして返す（実行後に一時ディレクトリが消えることも確認する）
        AiAgent agent = new AiAgent("images",
                "if exist \"%PPAP2_IMAGES_DIR%\\page-0001.jpg\" "
                + "(echo 1	0	0	10	10	%PPAP2_IMAGES_DIR%"
                + " > \"%PPAP2_RESULT_FILE%\") else (exit /b 9)"
                + " & rem {pdf}", true);
        try (AiReviewService service = new AiReviewService()) {
            AiReviewResult result = service.review(agent, pdf, 1)
                    .get(30, TimeUnit.SECONDS);
            assertEquals(1, result.size());
            Path imagesDirectory = Path.of(result.items().get(0).message());
            assertFalse(Files.exists(imagesDirectory),
                    "一時画像ディレクトリは実行後に削除される");
        }
    }

    @Test
    void streamsStdoutAndStderrToListener() throws Exception {
        assumeWindows();
        Path pdf = Files.createFile(tempDir.resolve("dummy.pdf"));
        AiAgent agent = new AiAgent("stream",
                "echo 1	0	0	10	10	ok & echo err 1>&2 & rem {pdf}");
        List<String> standardOutput = Collections.synchronizedList(new ArrayList<>());
        List<String> standardError = Collections.synchronizedList(new ArrayList<>());
        try (AiReviewService service = new AiReviewService()) {
            AiReviewResult result = service.review(agent, pdf, 1,
                    (isError, line) -> (isError ? standardError : standardOutput).add(line))
                    .get(30, TimeUnit.SECONDS);
            assertEquals(1, result.size());
            assertTrue(standardOutput.stream().anyMatch(
                    line -> line.startsWith("1	0	0	10	10	ok")),
                    standardOutput.toString());
            assertTrue(standardError.stream().anyMatch(
                    line -> line.strip().startsWith("err")), standardError.toString());
        }
    }

    @Test
    void reportsNonZeroExitCode() throws Exception {
        assumeWindows();
        Path pdf = Files.createFile(tempDir.resolve("dummy.pdf"));
        AiAgent agent = new AiAgent("fail", "exit /b 3 & rem {pdf}");
        try (AiReviewService service = new AiReviewService()) {
            service.review(agent, pdf, 1).get(30, TimeUnit.SECONDS);
            fail("異常終了はエラーになる");
        } catch (ExecutionException e) {
            assertTrue(rootMessage(e).contains("終了コード 3"), rootMessage(e));
        }
    }

    @Test
    void rejectsUnconfiguredAgent() throws Exception {
        Path pdf = Files.createFile(tempDir.resolve("dummy.pdf"));
        try (AiReviewService service = new AiReviewService()) {
            service.review(new AiAgent("", ""), pdf, 1).get(30, TimeUnit.SECONDS);
            fail("未設定の AI エージェントはエラーになる");
        } catch (ExecutionException e) {
            assertTrue(rootMessage(e).contains("設定されていません"), rootMessage(e));
        }
    }

    private static void assumeWindows() {
        assumeTrue(System.getProperty("os.name", "").toLowerCase(Locale.ROOT)
                .contains("win"), "Windows の cmd.exe を前提とするテスト");
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? "" : cause.getMessage();
    }
}
