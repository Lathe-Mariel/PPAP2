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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/** AIエージェントの起動コードへ PDF パスを埋め込む処理のテスト（改修）。 */
class AiReviewServiceCommandTest {

    private static final Path PDF = Path.of("C:/work/校正 原稿.pdf")
            .toAbsolutePath().normalize();

    @Test
    void replacesPlaceholderWithQuotedAbsolutePath() {
        String command = AiReviewService.buildCommandLine(
                "python agent.py --input {pdf}", PDF);
        assertFalse(command.contains("{pdf}"));
        assertTrue(command.contains("\"" + PDF + "\""), command);
    }

    @Test
    void doesNotDoubleQuotePlaceholder() {
        String command = AiReviewService.buildCommandLine(
                "python agent.py \"{pdf}\"", PDF);
        assertTrue(command.contains("\"" + PDF + "\""), command);
        assertFalse(command.contains("\"\"" + PDF), command);
    }

    @Test
    void appendsPathWhenPlaceholderIsMissing() {
        String command = AiReviewService.buildCommandLine("python agent.py", PDF);
        assertEquals("python agent.py \"" + PDF + "\"", command);
    }

    @Test
    void rejectsOllamaCommandWithoutSubcommand() {
        AiReviewException error = assertThrows(AiReviewException.class,
                () -> AiReviewService.validateAgentCommand(
                        "ollama --model deepseek-v4.1-flash:cloud"));
        assertTrue(error.getMessage().contains(
                "ollama launch claude --model"), error.getMessage());
        assertThrows(AiReviewException.class,
                () -> AiReviewService.validateAgentCommand("ollama"));
        assertThrows(AiReviewException.class,
                () -> AiReviewService.validateAgentCommand("ollama {pdf}"));
    }

    @Test
    void rejectsOllamaRunBecauseItCannotReadPdf() {
        AiReviewException error = assertThrows(AiReviewException.class,
                () -> AiReviewService.validateAgentCommand(
                        "ollama run deepseek-v4.1-flash:cloud"));
        assertTrue(error.getMessage().contains("ollama launch claude --model"),
                error.getMessage());
        assertTrue(error.getMessage().contains("PDF の読み取り"), error.getMessage());
    }

    @Test
    void acceptsOllamaLaunchClaudeAndOtherAgents() {
        assertDoesNotThrow(() -> AiReviewService.validateAgentCommand(
                "ollama launch claude --model deepseek-v4.1-flash:cloud"));
        assertDoesNotThrow(() -> AiReviewService.validateAgentCommand(
                "claude --model x"));
        assertDoesNotThrow(() -> AiReviewService.validateAgentCommand(
                "python agent.py --input {pdf}"));
    }

    @Test
    void makesOllamaLaunchClaudeNonInteractiveWithPrompt() {
        String command = AiReviewService.buildCommandLine(
                "ollama launch claude --model deepseek-v4.1-flash:cloud", PDF);
        // Ollama の CI 用形式: --yes -- -p ...（非対話モード）
        assertTrue(command.contains(" --yes -- -p "), command);
        assertEquals(1, count(command, "--yes"), command);
        assertEquals(1, count(command, " -p "), command);
        assertTrue(command.contains("You are a PDF proofreader"), command);
        assertTrue(command.contains(PDF.toString()), command);
        // PDF 読み取りと pdftotext の実行を許可する
        assertTrue(command.contains("--allowedTools \"Read\" \"Bash(pdftotext *)\""), command);
        assertTrue(command.contains("Bash(pdftotext.exe *)"), command);
        assertTrue(command.contains("--add-dir"), command);
        // PDF パスを単独の引数として末尾に追加しない（プロンプト内に含める）
        assertFalse(command.endsWith("\"" + PDF + "\""), command);
    }

    @Test
    void keepsAlreadyConfiguredClaudeFlags() {
        String command = AiReviewService.buildCommandLine(
                "ollama launch claude --model x --yes -- -p", PDF);
        assertEquals(1, count(command, "--yes"), command);
        assertEquals(1, count(command, " -- "), command);
        assertEquals(1, count(command, " -p "), command);
        assertTrue(command.contains("-p \""
                + AiReviewService.buildPrompt(PDF, 1) + "\""), command);
    }

    @Test
    void makesPlainClaudeNonInteractive() {
        String command = AiReviewService.buildCommandLine("claude --model x", PDF);
        assertTrue(command.startsWith("claude --model x -p "), command);
        assertTrue(command.contains("--allowedTools"), command);
        assertFalse(command.contains("--yes"), command);
    }

    @Test
    void makesCopilotNonInteractiveWithPromptAndAllowedDirectories() {
        String command = AiReviewService.buildCommandLine("copilot", PDF);
        assertTrue(command.startsWith("copilot -p \""), command);
        assertTrue(command.contains("You are a PDF proofreader"), command);
        assertTrue(command.contains("--allow-all-tools"), command);
        assertTrue(command.contains("--silent"), command);
        assertTrue(command.contains("--no-color"), command);
        assertTrue(command.contains("--add-dir \"" + PDF.getParent() + "\""), command);
        // PDF パスを単独の引数として末尾に追加しない（プロンプト内に含める）
        assertFalse(command.endsWith("\"" + PDF + "\""), command);
    }

    @Test
    void keepsCopilotOptionsAndAddsImageDirectory() {
        Path imageDir = Path.of("C:/temp/ppap2-ai-pages-test");
        String command = AiReviewService.buildCommandLine(
                "copilot --model gpt-5 --allow-all-tools", PDF, "prompt",
                List.of(imageDir));
        assertTrue(command.contains("--model gpt-5"), command);
        assertTrue(command.contains("-p \"prompt\""), command);
        assertEquals(1, count(command, "--allow-all-tools"), command);
        assertTrue(command.contains("--add-dir \"" + imageDir + "\""), command);
        assertTrue(command.contains("--add-dir \"" + PDF.getParent() + "\""), command);
    }

    @Test
    void copilotDoesNotDuplicatePromptFlag() {
        String command = AiReviewService.buildCommandLine("copilot -p", PDF);
        assertEquals(1, count(command, " -p "), command);
        assertTrue(command.contains("-p \"You are a PDF proofreader"), command);
    }

    @Test
    void replacesPromptPlaceholderForCustomCommand() {
        String command = AiReviewService.buildCommandLine(
                "python agent.py --task {prompt}", PDF);
        assertTrue(command.startsWith("python agent.py --task \""), command);
        assertTrue(command.contains("You are a PDF proofreader"), command);
        assertFalse(command.endsWith("\"" + PDF + "\""), command);
    }

    @Test
    void buildsImagePromptWithScaleAndPaths() {
        Path imageDir = Path.of("C:/temp/ppap2-ai-pages-test");
        AiPageImageRenderer.Images images =
                new AiPageImageRenderer.Images(imageDir, 3, 2.0, List.of());
        String prompt = AiReviewService.buildPrompt(PDF, 3, images);
        assertTrue(prompt.contains(imageDir.toString()), prompt);
        assertTrue(prompt.contains("page-0001.jpg"), prompt);
        assertTrue(prompt.contains("page-0003.jpg"), prompt);
        assertTrue(prompt.contains("normalized values from 0.0 to 1.0"), prompt);
        assertTrue(prompt.contains("fractions of the image"), prompt);
        assertTrue(prompt.contains(
                "page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message"), prompt);
    }

    @Test
    void includesUserPromptInTextPrompt() {
        String userPrompt = "「テストケース」の表記を「テスト・ケース」に統一する";
        String prompt = AiReviewService.buildPrompt(PDF, 2, null, userPrompt);
        assertTrue(prompt.contains("additional instructions from the user"), prompt);
        assertTrue(prompt.contains(userPrompt), prompt);
        // 座標・TSV 形式の指示は維持される
        assertTrue(prompt.contains(
                "page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message"), prompt);
    }

    @Test
    void includesUserPromptInImagePrompt() {
        Path imageDir = Path.of("C:/temp/ppap2-ai-pages-test");
        AiPageImageRenderer.Images images =
                new AiPageImageRenderer.Images(imageDir, 1, 2.0, List.of());
        String userPrompt = "誤字を優先して指摘する";
        String prompt = AiReviewService.buildPrompt(PDF, 1, images, userPrompt);
        assertTrue(prompt.contains(userPrompt), prompt);
        assertTrue(prompt.contains("normalized values from 0.0 to 1.0"), prompt);
    }

    @Test
    void blankUserPromptKeepsDefaultPrompt() {
        assertEquals(AiReviewService.buildPrompt(PDF, 2),
                AiReviewService.buildPrompt(PDF, 2, null, "   "));
    }

    @Test
    void correctionMarkPromptRequestsSevenFieldTsv() {
        String prompt = AiReviewService.buildPrompt(PDF, 2, null, null, true);
        assertTrue(prompt.contains("校正記号"), prompt);
        assertTrue(prompt.contains(
                "page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>mark<TAB>text"), prompt);
        assertTrue(prompt.contains("delete: delete the text"), prompt);
        assertTrue(prompt.contains("insert: insert `text`"), prompt);
        assertTrue(prompt.contains("replace: replace the text"), prompt);
        assertTrue(prompt.contains("note: a general comment"), prompt);
        assertFalse(prompt.contains(
                "page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message"), prompt);
    }

    @Test
    void imageCorrectionMarkPromptRequestsMarks() {
        Path imageDir = Path.of("C:/temp/ppap2-ai-pages-test");
        AiPageImageRenderer.Images images =
                new AiPageImageRenderer.Images(imageDir, 1, 2.0, List.of());
        String prompt = AiReviewService.buildPrompt(PDF, 1, images, null, true);
        assertTrue(prompt.contains(
                "page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>mark<TAB>text"), prompt);
        assertTrue(prompt.contains("normalized values from 0.0 to 1.0"), prompt);
        assertTrue(prompt.contains("校正記号"), prompt);
    }

    @Test
    void agentDefaultsToPlainReview() {
        AiAgent plain = new AiAgent("n", "c");
        assertFalse(plain.sendAsImages());
        assertFalse(plain.correctionMarks());
        assertFalse(new AiAgent("n", "c", true).correctionMarks());
        assertTrue(new AiAgent("n", "c", false, true).correctionMarks());
    }

    @Test
    void addsImageDirectoryToClaudeAllowedDirectories() {
        Path imageDir = Path.of("C:/temp/ppap2-ai-pages-test");
        String command = AiReviewService.buildCommandLine(
                "ollama launch claude --model x", PDF, "prompt", List.of(imageDir));
        assertTrue(command.contains("--add-dir"), command);
        assertTrue(command.contains("\"" + imageDir + "\""), command);
        assertTrue(command.contains("\"" + PDF.getParent() + "\""), command);
    }

    @Test
    void imageModeDoesNotAllowPdfToText() {
        Path imageDir = Path.of("C:/temp/ppap2-ai-pages-test");
        String command = AiReviewService.buildCommandLine(
                "ollama launch claude --model x", PDF, "prompt",
                List.of(imageDir), false);
        assertTrue(command.contains("--allowedTools \"Read\""), command);
        assertFalse(command.contains("pdftotext"), command);
        assertTrue(command.contains("\"" + imageDir + "\""), command);
    }

    @Test
    void agentDefaultsToTextMode() {
        assertFalse(new AiAgent("n", "c").sendAsImages());
        assertTrue(new AiAgent("n", "c", true).sendAsImages());
    }

    private static int count(String text, String token) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(token, index)) >= 0) {
            count++;
            index += token.length();
        }
        return count;
    }
}
