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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 設定された起動コードで AI エージェントを実行し、校正結果を受け取る（改修）。
 *
 * <p>起動コードは OS のシェルで実行する（Windows は PowerShell、それ以外は
 * {@code /bin/sh}・改修）。{@code {pdf}} を開いている PDF の
 * 絶対パス（引用符付き）に置き換える。{@code {pdf}} が無い場合は末尾に
 * PDF のパスを追加するため、利用者は「AI エージェントの起動コマンド」だけを
 * 設定すればよい。{@code claude} / {@code ollama launch claude} の場合は、
 * 対話モードで止まらないよう非対話モード（{@code --yes -- -p "<prompt>"}）と
 * 校正プロンプトを自動で付ける。{@code copilot}（GitHub Copilot CLI）の場合は
 * {@code -p "<prompt>" --allow-all-tools} と PDF フォルダの {@code --add-dir} を
 * 自動で付ける（改修）。実行時には環境変数 {@code PPAP2_PDF}（PDFの絶対パス）、
 * {@code PPAP2_PAGE_COUNT}、{@code PPAP2_RESULT_FORMAT=tsv}、
 * {@code PPAP2_RESULT_FILE}（結果の出力先ファイル）も設定する。</p>
 *
 * <p>結果は {@code PPAP2_RESULT_FILE} が書かれていればそちらを優先し、
 * 無ければ標準出力を UTF-8 の TSV として {@link AiReviewParser} で解析する。
 * 標準エラーは診断用で、異常終了時にエラーメッセージへ含める。</p>
 *
 * <p>「画像で渡す」設定が ON の場合は {@link AiPageImageRenderer} で PDF の各ページを
 * JPEG 化して一時フォルダへ置き、そのフォルダをプロンプトと環境変数で渡す。
 * 結果の座標は画像内の正規化座標（0.0〜1.0）として受け取り、ページ表示サイズを
 * 掛けて表示ポイントへ換算する（画像の縮小表示に影響されない・改修）。</p>
 *
 * <p>「校正記号で赤入れ」設定が ON の場合は、校正記号
 * （delete / insert / replace / note）付きの7項目形式で結果を要求し、
 * {@link AiReviewParser} が {@link AiReviewMark} として解析する（改修）。
 * 結果は PDF へ保存せず、ビューワの表示専用オーバーレイに描画する。</p>
 */
public final class AiReviewService implements AutoCloseable {

    /** AIエージェントの応答待ち上限（分）。 */
    private static final int TIMEOUT_MINUTES = 10;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ppap2-ai");
        thread.setDaemon(true);
        return thread;
    });

    /** 実行中のプロセス（{@link #close()} で停止するため）。 */
    private volatile Process running;

    /**
     * AI校正をバックグラウンドで実行する。呼び出し側は通常作業を続けられる。
     *
     * @param agent     使用する AI エージェント
     * @param pdf       開いている PDF ファイル
     * @param pageCount PDF のページ数（結果のページ番号検証用）
     */
    public CompletableFuture<AiReviewResult> review(AiAgent agent, Path pdf, int pageCount) {
        return review(agent, pdf, pageCount, null);
    }

    /**
     * AI校正を実行し、エージェントの出力を1行ずつ {@code listener} へ流す（改修）。
     *
     * @param listener 出力リスナー（null 可）。呼び出しは読み取りスレッドで行われる
     */
    public CompletableFuture<AiReviewResult> review(AiAgent agent, Path pdf, int pageCount,
            AiOutputListener listener) {
        return review(agent, pdf, pageCount, null, listener);
    }

    /**
     * AI校正を実行する（利用者の追加プロンプト付き・改修）。
     *
     * @param userPrompt 校正プロンプトへ追加する利用者の指示（null・空なら既定のみ）
     * @param listener   出力リスナー（null 可）。呼び出しは読み取りスレッドで行われる
     */
    public CompletableFuture<AiReviewResult> review(AiAgent agent, Path pdf, int pageCount,
            String userPrompt, AiOutputListener listener) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return run(agent, pdf, pageCount, userPrompt, listener);
            } catch (AiReviewException e) {
                throw new CompletionException(e);
            } catch (IOException | RuntimeException e) {
                throw new CompletionException(new AiReviewException(
                        "AIエージェントの実行に失敗しました: " + messageOf(e), e));
            }
        }, executor);
    }

    private AiReviewResult run(AiAgent agent, Path pdf, int pageCount,
            String userPrompt, AiOutputListener listener)
            throws IOException, AiReviewException {
        if (agent == null || !agent.isConfigured()) {
            throw new AiReviewException("AIエージェントが設定されていません。");
        }
        // 「ollama --model ...」のようにサブコマンドを書かない設定を事前に検出する。
        // そのまま実行すると PDF パスが Ollama のサブコマンドとして解釈され、
        // 「unknown command "...pdf" for "ollama"」で失敗するため（改修）。
        validateAgentCommand(agent.command());
        String absolutePdf = pdf.toAbsolutePath().normalize().toString();
        AiPageImageRenderer.Images images = null;
        try {
            if (agent.sendAsImages()) {
                try {
                    images = AiPageImageRenderer.render(pdf);
                } catch (IOException | RuntimeException e) {
                    throw new AiReviewException(
                            "PDFの画像化に失敗しました: " + messageOf(e), e);
                }
            }
            String prompt = buildPrompt(pdf, pageCount, images, userPrompt,
                    agent.correctionMarks());
            List<Path> extraDirs = images == null
                    ? List.of() : List.of(images.directory());
            String commandLine = buildCommandLine(
                    agent.command(), pdf, prompt, extraDirs, images == null);
            // 起動コマンドが見つからない場合、cmd.exe の分かりにくいエラーではなく
            // 対処方法を示すメッセージにする（改修）
            verifyLauncher(commandLine);
            // 結果ファイル（任意）。エージェントが標準出力にログ等を混ぜる場合でも、
            // このファイルへ TSV を書けばアプリが自動で読む（改修）
            Path resultFile = Files.createTempFile("ppap2-ai-result-", ".tsv");
            Process process;
            try {
                ProcessBuilder builder = newProcessBuilder(commandLine);
                ensurePdfToTextOnPath(builder);
                builder.environment().put("PPAP2_PDF", absolutePdf);
                builder.environment().put("PPAP2_PAGE_COUNT", Integer.toString(pageCount));
                builder.environment().put("PPAP2_RESULT_FORMAT", "tsv");
                builder.environment().put("PPAP2_RESULT_FILE",
                        resultFile.toAbsolutePath().normalize().toString());
                if (images != null) {
                    builder.environment().put("PPAP2_IMAGES_DIR",
                            images.directory().toAbsolutePath().normalize().toString());
                    builder.environment().put("PPAP2_IMAGES_SCALE",
                            Double.toString(images.scale()));
                }
                process = builder.start();
            } catch (IOException | RuntimeException e) {
                deleteQuietly(resultFile);
                throw e;
            }
            running = process;
            // 非対話実行: エージェントが標準入力待ちで止まらないよう EOF を送る
            try {
                process.getOutputStream().close();
            } catch (IOException ignore) {
                // クローズ失敗は無視する
            }
            try {
                ByteArrayOutputStream stdout = new ByteArrayOutputStream();
                ByteArrayOutputStream stderr = new ByteArrayOutputStream();
                Thread stdoutReader = Thread.ofVirtual()
                        .name("ppap2-ai-stdout")
                        .start(() -> drain(process.getInputStream(), stdout, false, listener));
                Thread stderrReader = Thread.ofVirtual()
                        .name("ppap2-ai-stderr")
                        .start(() -> drain(process.getErrorStream(), stderr, true, listener));
                boolean exited = process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES);
                if (!exited) {
                    process.destroyForcibly();
                    throw new AiReviewException(
                            "AIエージェントが時間内に応答しませんでした（"
                            + TIMEOUT_MINUTES + "分）。");
                }
                joinQuietly(stdoutReader);
                joinQuietly(stderrReader);
                int exitCode = process.exitValue();
                if (exitCode != 0) {
                    String diagnostics = (decode(stderr.toByteArray()) + "\n"
                            + decode(stdout.toByteArray())).strip();
                    throw new AiReviewException("AIエージェントが異常終了しました"
                            + "（終了コード " + exitCode + "）。"
                            + authenticationHint(diagnostics)
                            + launcherDiagnosticHint(diagnostics)
                            + tail(diagnostics));
                }
                // 結果ファイルが書かれていればそちらを優先し、無ければ標準出力を使う
                byte[] result = Files.isRegularFile(resultFile)
                        && Files.size(resultFile) > 0
                        ? Files.readAllBytes(resultFile)
                        : stdout.toByteArray();
                // 画像モードでは正規化座標をページ表示サイズへ掛けて表示ポイントへ直す
                return AiReviewParser.parse(decode(result), pageCount,
                        images == null ? null : images.pageSizes(),
                        agent.correctionMarks());
            } catch (InterruptedException e) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new AiReviewException("AI校正が中断されました。", e);
            } finally {
                running = null;
                deleteQuietly(resultFile);
            }
        } finally {
            if (images != null) {
                images.close();
            }
        }
    }

    /** 一時結果ファイルを削除する（失敗は無視・改修）。 */
    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignore) {
            // 削除失敗は無視する
        }
    }

    /** 起動コードへ PDF のパスを埋め込む（テスト用に package-private）。 */
    static String buildCommandLine(String template, Path pdf) {
        return buildCommandLine(template, pdf, buildPrompt(pdf, 1));
    }

    /**
     * 起動コードを実際のコマンドラインへ展開する（改修）。
     *
     * <p>Claude Code（{@code claude} / {@code ollama launch claude}）を検出した
     * 場合は、対話モードになって応答が返らないため、非対話モード用のフラグと
     * 校正プロンプトを自動で付ける。それ以外のコマンドには PDF のパスを渡す。</p>
     */
    static String buildCommandLine(String template, Path pdf, String prompt) {
        return buildCommandLine(template, pdf, prompt, List.of());
    }

    /** 追加で AI にアクセスさせたいディレクトリ（画像の一時フォルダ等）も指定する。 */
    static String buildCommandLine(String template, Path pdf, String prompt,
            List<Path> extraDirs) {
        return buildCommandLine(template, pdf, prompt, extraDirs, true);
    }

    /**
     * @param allowPdfToText Claude に {@code pdftotext} の実行を許可するか。
     *                      画像モードでは画像ピクセル座標と混同しないよう許可しない。
     */
    static String buildCommandLine(String template, Path pdf, String prompt,
            List<Path> extraDirs, boolean allowPdfToText) {
        String command = template == null ? "" : template.strip();
        String quotedPath = quote(pdf.toAbsolutePath().normalize().toString());
        if (isClaudeLauncher(command)) {
            return buildClaudeCommand(command, prompt, pdf, extraDirs, allowPdfToText);
        }
        if (isCopilotLauncher(command)) {
            return buildCopilotCommand(command, prompt, pdf, extraDirs);
        }
        if (command.contains("{prompt}")) {
            String quotedPrompt = quote(prompt);
            return command.replace("\"{prompt}\"", quotedPrompt)
                    .replace("'{prompt}'", quotedPrompt)
                    .replace("{prompt}", quotedPrompt);
        }
        if (command.contains("{pdf}")) {
            // ユーザーが {pdf} を引用符で括っている場合も二重引用にしない
            return command.replace("\"{pdf}\"", quotedPath)
                    .replace("'{pdf}'", quotedPath)
                    .replace("{pdf}", quotedPath);
        }
        return command + " " + quotedPath;
    }

    /** AI エージェントへ渡す校正プロンプト（改修）。 */
    static String buildPrompt(Path pdf, int pageCount) {
        return buildPrompt(pdf, pageCount, null, null, false);
    }

    /**
     * 校正プロンプトを組み立てる（改修）。
     * {@code images} が null なら PDF テキスト（pdftotext）方式、非 null なら画像方式。
     */
    static String buildPrompt(Path pdf, int pageCount,
            AiPageImageRenderer.Images images) {
        return buildPrompt(pdf, pageCount, images, null, false);
    }

    /**
     * 校正プロンプトを組み立てる（利用者の追加指示付き・改修）。
     *
     * @param userPrompt 設定ダイアログで入力された追加の校正指示（null・空なら既定のみ）
     */
    static String buildPrompt(Path pdf, int pageCount,
            AiPageImageRenderer.Images images, String userPrompt) {
        return buildPrompt(pdf, pageCount, images, userPrompt, false);
    }

    /**
     * 校正プロンプトを組み立てる（校正記号の赤入れ対応・改修）。
     *
     * @param userPrompt     設定ダイアログで入力された追加の校正指示（null・空なら既定のみ）
     * @param correctionMarks 「校正記号で赤入れ」が ON のエージェントか。
     *                        ON なら校正記号付きの7項目形式を指示する
     */
    static String buildPrompt(Path pdf, int pageCount,
            AiPageImageRenderer.Images images, String userPrompt,
            boolean correctionMarks) {
        if (images != null) {
            return buildImagePrompt(pdf, pageCount, images, userPrompt, correctionMarks);
        }
        String path = pdf.toAbsolutePath().normalize().toString();
        StringBuilder prompt = new StringBuilder();
        prompt.append("You are a PDF proofreader. Proofread the PDF file at `")
                .append(path).append("` (").append(pageCount).append(" pages). ")
                .append("First run `pdftotext -bbox -enc UTF-8 <PDF path, quoted if it contains ")
                .append("spaces> -` to read the PDF with word coordinates. ")
                .append("If the output is too large, process one page at a time with ")
                .append("`-f PAGE -l PAGE`. If pdftotext is unavailable, use the Read tool. ")
                .append("The output contains word elements like ")
                .append("<word xMin=NUMBER yMin=NUMBER xMax=NUMBER yMax=NUMBER>text</word>. ")
                .append("These coordinates are already in the output coordinate system ")
                .append("(top-left origin, page rotation applied, 100% zoom, y increasing downward). ")
                .append("Use them as-is; the page element's width/height may be unrotated. ")
                .append("Find typos, omissions, inconsistent notation, and other proofreading issues. ")
                .append(customInstruction(userPrompt));
        if (correctionMarks) {
            prompt.append(correctionMarkInstructions(
                    "For x, y, width, height use x=xMin, y=yMin, width=xMax-xMin, "
                    + "height=yMax-yMin from the word coordinates "
                    + "(for a finding spanning several words, use the union of their boxes). "));
        } else {
            prompt.append("Output ONLY TSV lines, one finding per line, with no header, no commentary, ")
                    .append("and no Markdown code fences. Separate the six fields with actual TAB ")
                    .append("characters: page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message. ")
                    .append("page is 1-based. For x, y, width, height use x=xMin, y=yMin, ")
                    .append("width=xMax-xMin, height=yMax-yMin from the word coordinates ")
                    .append("(for a finding spanning several words, use the union of their boxes). ")
                    .append("If there are no findings, output nothing.");
        }
        return prompt.toString();
    }

    /** 利用者の追加指示をプロンプトへ差し込む文にする（空なら空文字・改修）。 */
    private static String customInstruction(String userPrompt) {
        String trimmed = userPrompt == null ? "" : userPrompt.strip();
        if (trimmed.isEmpty()) {
            return "";
        }
        return "Also follow these additional instructions from the user: "
                + trimmed + " ";
    }

    /**
     * 校正記号（赤入れ）で返させるための出力形式の指示（改修）。
     *
     * @param boxInstruction 矩形（x, y, width, height）の求め方の説明
     */
    private static String correctionMarkInstructions(String boxInstruction) {
        return "Act as a Japanese copy editor and indicate each finding with a "
                + "proofreading mark (校正記号). "
                + "Output ONLY TSV lines, one mark per line, with no header, no commentary, "
                + "and no Markdown code fences. Separate the seven fields with actual TAB "
                + "characters: page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>mark<TAB>text. "
                + "page is 1-based. " + boxInstruction
                + "mark is one of: delete, insert, replace, note. "
                + "delete: delete the text in the rectangle. "
                + "insert: insert `text` at the rectangle. "
                + "replace: replace the text in the rectangle with `text`. "
                + "note: a general comment; `text` is the comment. "
                + "Use delete, insert and replace for concrete corrections; "
                + "use note only when no concrete correction applies. "
                + "If there are no findings, output nothing.";
    }

    /** ページ画像を渡す場合の校正プロンプト（改修）。 */
    private static String buildImagePrompt(Path pdf, int pageCount,
            AiPageImageRenderer.Images images, String userPrompt,
            boolean correctionMarks) {
        String directory = images.directory().toAbsolutePath().normalize().toString();
        String first = AiPageImageRenderer.fileName(1);
        String last = AiPageImageRenderer.fileName(images.pageCount());
        double scale = images.scale();
        StringBuilder prompt = new StringBuilder();
        prompt.append("You are a PDF proofreader. Proofread the PDF at `")
                .append(pdf.toAbsolutePath().normalize()).append("` (")
                .append(pageCount).append(" pages). ")
                .append("Read the page images in the directory `").append(directory)
                .append("`, named from `").append(first).append("` to `").append(last)
                .append("` (page-0001.jpg is page 1, page-0002.jpg is page 2, and so on). ")
                .append("The images are rendered at ").append(Math.round(scale * 100))
                .append("% zoom for readability. ")
                .append("Output x, y, width, height as normalized values from 0.0 to 1.0 ")
                .append("relative to the page image: x and width are fractions of the image ")
                .append("width; y and height are fractions of the image height ")
                .append("(for example, x=0.5 is the horizontal center). ")
                .append("The application converts them to PDF display points automatically. ")
                .append("Read every page image and proofread it. ")
                .append("Find typos, omissions, inconsistent notation, and other proofreading issues. ")
                .append(customInstruction(userPrompt));
        if (correctionMarks) {
            prompt.append(correctionMarkInstructions(""));
        } else {
            prompt.append("Output ONLY TSV lines, one finding per line, with no header, no commentary, ")
                    .append("and no Markdown code fences. Separate the six fields with actual TAB ")
                    .append("characters: page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message. ")
                    .append("page is 1-based. If there are no findings, output nothing.");
        }
        return prompt.toString();
    }

    /** {@code claude} または {@code ollama launch claude} の起動コマンドか。 */
    private static boolean isClaudeLauncher(String command) {
        List<String> tokens = tokenize(command);
        if (tokens.isEmpty()) {
            return false;
        }
        String first = executableName(tokens.get(0));
        if ("claude".equals(first)) {
            return true;
        }
        return "ollama".equals(first) && tokens.size() >= 3
                && "launch".equalsIgnoreCase(tokens.get(1))
                && "claude".equals(executableName(tokens.get(2)));
    }

    /**
     * Claude Code を非対話で実行するコマンドラインを組み立てる（改修）。
     * {@code ollama launch} では {@code --yes} と {@code --} が必要。
     */
    private static String buildClaudeCommand(String command, String prompt, Path pdf,
            List<Path> extraDirs, boolean allowPdfToText) {
        List<String> tokens = tokenize(command);
        boolean ollamaLaunch = !tokens.isEmpty()
                && "ollama".equals(executableName(tokens.get(0)))
                && tokens.size() >= 2 && "launch".equalsIgnoreCase(tokens.get(1));
        String built = command;
        if (ollamaLaunch && !tokens.contains("--yes")) {
            int delimiter = indexOfToken(built, "--");
            built = delimiter >= 0
                    ? built.substring(0, delimiter) + "--yes " + built.substring(delimiter)
                    : built + " --yes";
            tokens = tokenize(built);
        }
        if (ollamaLaunch && !tokens.contains("--")) {
            built = built + " --";
            tokens = tokenize(built);
        }
        if (!tokens.contains("-p") && !tokens.contains("--print")) {
            built = built + " -p";
        }
        // プロンプトは位置引数。可変長オプション（--allowedTools / --add-dir）より
        // 前に置かないと、それらがプロンプトを値として飲み込んでしまう（改修）
        built = built + " " + quote(prompt);
        // PDF 読み取り（Read）と pdftotext の実行を非対話モードでも許可する（改修）
        if (!tokens.contains("--allowedTools") && !tokens.contains("--allowed-tools")) {
            built = built + " --allowedTools \"Read\"";
            if (allowPdfToText) {
                built = built + " \"Bash(pdftotext *)\" \"Bash(pdftotext.exe *)\"";
            }
        }
        List<Path> directories = collectDirectories(pdf, extraDirs);
        if (!directories.isEmpty() && !tokens.contains("--add-dir")) {
            built = built + " --add-dir";
            for (Path directory : directories) {
                built = built + " " + quote(directory.toString());
            }
        }
        return built;
    }

    /**
     * GitHub Copilot CLI の起動コマンドか（改修）。
     *
     * <p>プログラムモード用の {@code -p} / {@code --prompt} が無ければ追加し、
     * ツール実行の確認で止まらないよう {@code --allow-all-tools} を付ける。
     * PDF と画像のフォルダは {@code --add-dir} で参照を許可する。</p>
     */
    private static boolean isCopilotLauncher(String command) {
        List<String> tokens = tokenize(command);
        return !tokens.isEmpty() && "copilot".equals(executableName(tokens.get(0)));
    }

    private static String buildCopilotCommand(String command, String prompt, Path pdf,
            List<Path> extraDirs) {
        String built = command;
        List<String> tokens = tokenize(built);
        boolean hasPromptFlag = false;
        for (String token : tokens) {
            if ("-p".equals(token) || "--prompt".equals(token)
                    || token.startsWith("--prompt=")) {
                hasPromptFlag = true;
                break;
            }
        }
        // {prompt} / {pdf} を書いている場合はその位置へ埋め込む
        boolean hasPromptPlaceholder = built.contains("{prompt}");
        if (built.contains("{pdf}")) {
            built = replacePdf(built, quote(pdf.toAbsolutePath().normalize().toString()));
        }
        if (hasPromptPlaceholder) {
            built = replacePrompt(built, quote(prompt));
        } else if (hasPromptFlag) {
            // -p / --prompt の値が無い場合だけ校正プロンプトを続ける
            boolean promptFollows = !tokens.isEmpty()
                    && ("-p".equals(tokens.get(tokens.size() - 1))
                        || "--prompt".equals(tokens.get(tokens.size() - 1)));
            if (promptFollows) {
                built = built + " " + quote(prompt);
            }
        } else {
            built = built + " -p " + quote(prompt);
        }
        boolean allowAllTools = tokens.contains("--allow-all-tools")
                || tokens.contains("--allow-all")
                || tokens.contains("--yolo")
                || tokens.contains("--dangerously-skip-permissions");
        if (!allowAllTools) {
            built = built + " --allow-all-tools";
        }
        // 校正結果（TSV）だけを標準出力へ出し、統計や色のエスケープを混ぜない
        if (!tokens.contains("--silent") && !tokens.contains("-s")) {
            built = built + " --silent";
        }
        if (!tokens.contains("--no-color")) {
            built = built + " --no-color";
        }
        if (!tokens.contains("--allow-all-paths")) {
            for (Path directory : collectDirectories(pdf, extraDirs)) {
                built = built + " --add-dir " + quote(directory.toString());
            }
        }
        return built;
    }

    /** プロンプトのプレースホルダーを置換する（引用符付き・引用符なしの両方）。 */
    private static String replacePrompt(String command, String quotedPrompt) {
        return command.replace("\"{prompt}\"", quotedPrompt)
                .replace("'{prompt}'", quotedPrompt)
                .replace("{prompt}", quotedPrompt);
    }

    /** PDF パスのプレースホルダーを置換する（引用符付き・引用符なしの両方）。 */
    private static String replacePdf(String command, String quotedPath) {
        return command.replace("\"{pdf}\"", quotedPath)
                .replace("'{pdf}'", quotedPath)
                .replace("{pdf}", quotedPath);
    }

    /** PDF のフォルダと追加フォルダ（画像の一時フォルダ等）を重複なく集める。 */
    private static List<Path> collectDirectories(Path pdf, List<Path> extraDirs) {
        List<Path> directories = new ArrayList<>();
        Path parent = pdf.toAbsolutePath().normalize().getParent();
        if (parent != null) {
            directories.add(parent);
        }
        if (extraDirs != null) {
            for (Path directory : extraDirs) {
                if (directory == null) {
                    continue;
                }
                Path normalized = directory.toAbsolutePath().normalize();
                if (!directories.contains(normalized)) {
                    directories.add(normalized);
                }
            }
        }
        return directories;
    }

    /**
     * 起動コードの先頭コマンドが起動できるか確認する（改修）。
     *
     * <p>見つからない場合は、シェルの「コマンドが見つかりません」というメッセージ
     * ではなく、利用者が対処できる説明を返す。シェルの組み込みコマンドや
     * PowerShell のコマンドレット（{@code Get-Command} で解決できるもの）は
     * チェックしない。</p>
     */
    private static void verifyLauncher(String commandLine) throws AiReviewException {
        List<String> tokens = tokenize(commandLine);
        if (tokens.isEmpty()) {
            return;
        }
        String token = tokens.get(0);
        // 環境変数展開や PowerShell の式・文（[Console]::... など）はシェルに任せる
        if (token.indexOf('%') >= 0 || SHELL_SYNTAX.matcher(token).find()) {
            return;
        }
        String name = executableName(token);
        if (isShellBuiltin(name) || resolveExecutable(token) != null
                || (isWindows() && resolvesInPowerShell(token))) {
            return;
        }
        StringBuilder message = new StringBuilder()
                .append("AIエージェントの起動コード「").append(token)
                .append("」が見つかりません。")
                .append("コマンドがインストールされているか、PATH が通っているか")
                .append("確認してください。");
        if ("copilot".equals(name)) {
            message.append("GitHub Copilot CLI は `winget install GitHub.Copilot` で")
                    .append("インストールできます（初回は copilot を起動して /login）。");
        }
        message.append("起動コードは 設定 → 設定 → AI タブの「設定」で変更できます。");
        throw new AiReviewException(message.toString());
    }

    /** 単純なコマンド名ではない（式・文・変数を含む）ことを判定する文字（改修）。 */
    private static final java.util.regex.Pattern SHELL_SYNTAX =
            java.util.regex.Pattern.compile("[\\[\\]{}()$'\"|;&@=+,!`]");

    /**
     * PowerShell のコマンド（コマンドレット・エイリアス・関数など）として解決できるか（改修）。
     * ファイルとして見つからない場合のフォールバック。
     */
    private static boolean resolvesInPowerShell(String token) {
        String script = "if (Get-Command '" + token.replace("'", "''")
                + "' -ErrorAction SilentlyContinue) { exit 0 } else { exit 1 }";
        String encoded = Base64.getEncoder().encodeToString(
                script.getBytes(StandardCharsets.UTF_16LE));
        Process process = null;
        try {
            process = new ProcessBuilder(powerShellExecutable(), "-NoLogo", "-NoProfile",
                    "-NonInteractive", "-EncodedCommand", encoded)
                    .redirectErrorStream(true)
                    .start();
            process.getOutputStream().close();
            process.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** PATH（Windows では PATHEXT も）から実行ファイルを探す（改修）。 */
    private static Path resolveExecutable(String token) {
        String name = token;
        if (name.isEmpty()) {
            return null;
        }
        boolean hasSeparator = name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || name.indexOf(':') >= 0;
        if (hasSeparator) {
            return findFile(name);
        }
        String pathValue = System.getenv("PATH");
        if (pathValue != null) {
            for (String entry : pathValue.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
                Path found = findFileIn(entry, name);
                if (found != null) {
                    return found;
                }
            }
        }
        // cmd.exe はカレントディレクトリも検索する
        if (isWindows()) {
            return findFileIn(System.getProperty("user.dir", "."), name);
        }
        return null;
    }

    private static Path findFile(String path) {
        try {
            Path file = Path.of(path);
            if (isRunnable(file)) {
                return file;
            }
            if (isWindows() && !hasExtension(path)) {
                for (String extension : pathExtensions()) {
                    Path candidate = Path.of(path + extension);
                    if (isRunnable(candidate)) {
                        return candidate;
                    }
                }
            }
        } catch (RuntimeException ignore) {
            // 不正なパスは見つからない扱いにする
        }
        return null;
    }

    private static Path findFileIn(String directory, String name) {
        if (directory == null || directory.isBlank()) {
            return null;
        }
        for (String extension : pathExtensions()) {
            try {
                Path candidate = Path.of(directory, name + extension);
                if (isRunnable(candidate)) {
                    return candidate;
                }
            } catch (RuntimeException ignore) {
                // 不正な PATH 要素は無視する
            }
        }
        return null;
    }

    private static boolean isRunnable(Path file) {
        return Files.isRegularFile(file) && (isWindows() || Files.isExecutable(file));
    }

    /** 実行ファイルとして探す拡張子（Windows は PATHEXT、それ以外は拡張子なし）。 */
    private static List<String> pathExtensions() {
        if (!isWindows()) {
            return List.of("");
        }
        List<String> extensions = new ArrayList<>();
        extensions.add("");
        String value = System.getenv("PATHEXT");
        if (value != null) {
            for (String extension : value.split(";")) {
                String trimmed = extension.strip();
                if (!trimmed.isEmpty() && !extensions.contains(trimmed.toLowerCase(Locale.ROOT))) {
                    extensions.add(trimmed.toLowerCase(Locale.ROOT));
                }
            }
        }
        for (String extension : List.of(".com", ".exe", ".bat", ".cmd")) {
            if (!extensions.contains(extension)) {
                extensions.add(extension);
            }
        }
        return extensions;
    }

    private static boolean hasExtension(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        String fileName = slash >= 0 ? name.substring(slash + 1) : name;
        int dot = fileName.lastIndexOf('.');
        return dot > 0 && dot < fileName.length() - 1;
    }

    /** cmd.exe / sh の組み込みコマンドか（見つからなくても起動できる）。 */
    private static boolean isShellBuiltin(String name) {
        return WINDOWS_BUILTINS.contains(name) || POSIX_BUILTINS.contains(name);
    }

    private static final Set<String> WINDOWS_BUILTINS = Set.of(
            "assoc", "break", "call", "cd", "chdir", "cls", "color", "copy", "date",
            "del", "dir", "dpath", "echo", "endlocal", "erase", "exit", "for", "ftype",
            "goto", "if", "keys", "md", "mkdir", "mklink", "move", "path", "pause",
            "popd", "prompt", "pushd", "rd", "rem", "ren", "rename", "rmdir", "set",
            "setlocal", "shift", "start", "time", "title", "type", "ver", "verify", "vol");

    private static final Set<String> POSIX_BUILTINS = Set.of(
            ".", ":", "[", "alias", "bg", "break", "cd", "command", "continue", "echo",
            "eval", "exec", "exit", "export", "false", "fg", "getopts", "hash", "jobs",
            "kill", "local", "printf", "pwd", "read", "return", "set", "shift", "test",
            "times", "trap", "true", "type", "ulimit", "umask", "unalias", "unset", "wait");

    /** 実行ファイル名（パス・拡張子を除いて小文字化）。 */
    private static String executableName(String token) {
        String name = token;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            name = name.substring(0, name.length() - 4);
        }
        return name.toLowerCase(Locale.ROOT);
    }

    /** 空白区切りのトークン化（二重引用符を考慮）。 */
    private static List<String> tokenize(String command) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            if (c == '"') {
                quoted = !quoted;
                continue;
            }
            if (!quoted && Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            current.append(c);
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    /** 引用符の外側にあるトークンの開始位置を返す（見つからなければ -1）。 */
    private static int indexOfToken(String text, String token) {
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                quoted = !quoted;
                continue;
            }
            if (quoted || (i > 0 && !Character.isWhitespace(text.charAt(i - 1)))) {
                continue;
            }
            if (!text.startsWith(token, i)) {
                continue;
            }
            int end = i + token.length();
            if (end == text.length() || Character.isWhitespace(text.charAt(end))) {
                return i;
            }
        }
        return -1;
    }

    private static String quote(String value) {
        return "\"" + value.replace("\"", "\\\"") + "\"";
    }

    /**
     * コマンドを実行するシェルを作る（改修）。
     *
     * <p>Windows では cmd.exe ではなく PowerShell を使う。PowerShell 7
     * （{@code pwsh}）があれば優先し、無ければ Windows PowerShell を使う。
     * 対話プロンプトやプロファイルの影響を避けるため
     * {@code -NoLogo -NoProfile -NonInteractive} で起動する。</p>
     */
    private static ProcessBuilder newProcessBuilder(String commandLine) {
        if (isWindows()) {
            // -Command へ文字列を渡すと引用符の解釈が崩れることがあるため、
            // UTF-16LE の Base64（-EncodedCommand）でスクリプトを渡す（改修）
            String encoded = Base64.getEncoder().encodeToString(
                    withPowerShellExitCode(commandLine)
                            .getBytes(StandardCharsets.UTF_16LE));
            return new ProcessBuilder(powerShellExecutable(), "-NoLogo", "-NoProfile",
                    "-NonInteractive", "-EncodedCommand", encoded);
        }
        return new ProcessBuilder("/bin/sh", "-c", commandLine);
    }

    /** 利用する PowerShell の実行ファイル名（PowerShell 7 を優先）。 */
    private static String powerShellExecutable() {
        return resolveExecutable("pwsh") != null ? "pwsh" : "powershell.exe";
    }

    /**
     * PowerShell の終了コードを、最後に実行した外部コマンドの結果へ合わせる（改修）。
     * これを付けないと、エージェントが失敗しても PowerShell が 0 で終了する。
     */
    private static String withPowerShellExitCode(String commandLine) {
        return commandLine + "\n"
                + "if ($LASTEXITCODE -ne $null -and $LASTEXITCODE -ne 0) { exit $LASTEXITCODE } "
                + "elseif (-not $?) { exit 1 } else { exit 0 }";
    }

    /**
     * AI エージェントの環境から {@code pdftotext} を見つけられるようにする（改修）。
     * Winget で導入した Poppler や Git 同梱のものを PATH に補完する。
     */
    private static void ensurePdfToTextOnPath(ProcessBuilder builder) {
        String executable = isWindows() ? "pdftotext.exe" : "pdftotext";
        String pathKey = builder.environment().containsKey("Path") ? "Path" : "PATH";
        String current = builder.environment().get(pathKey);
        if (current != null && containsExecutable(current, executable)) {
            return;
        }
        Path directory = findPdfToTextDirectory(executable);
        if (directory != null) {
            builder.environment().put(pathKey,
                    directory + File.pathSeparator + (current == null ? "" : current));
        }
    }

    private static boolean containsExecutable(String pathValue, String executable) {
        for (String entry : pathValue.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) {
                continue;
            }
            try {
                if (Files.isRegularFile(Path.of(entry, executable))) {
                    return true;
                }
            } catch (RuntimeException ignore) {
                // 不正な PATH 要素は無視する
            }
        }
        return false;
    }

    private static Path findPdfToTextDirectory(String executable) {
        if (!isWindows()) {
            return null;
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null) {
            return null;
        }
        Path packages = Path.of(localAppData, "Microsoft", "WinGet", "Packages");
        if (Files.isDirectory(packages)) {
            try (DirectoryStream<Path> packageDirs =
                         Files.newDirectoryStream(packages, "oschwartz10612.Poppler_*")) {
                for (Path packageDir : packageDirs) {
                    try (DirectoryStream<Path> versions =
                                 Files.newDirectoryStream(packageDir, "poppler-*")) {
                        for (Path version : versions) {
                            Path bin = version.resolve("Library").resolve("bin");
                            if (Files.isRegularFile(bin.resolve(executable))) {
                                return bin;
                            }
                        }
                    }
                }
            } catch (IOException | RuntimeException ignore) {
                // 探索できなくても処理は続行する
            }
        }
        // Git for Windows 同梱の pdftotext（Poppler 未導入時のフォールバック）
        Path gitBin = Path.of(localAppData, "Programs", "Git", "mingw64", "bin");
        return Files.isRegularFile(gitBin.resolve(executable)) ? gitBin : null;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT)
                .contains("win");
    }

    /**
     * プロセスの出力を読み取る。{@code listener} があれば改行単位で通知する（改修）。
     * 結果解析用の生データは常に {@code output} へ蓄積する。
     */
    private static void drain(InputStream input, ByteArrayOutputStream output,
            boolean standardError, AiOutputListener listener) {
        if (listener == null) {
            try (input) {
                input.transferTo(output);
            } catch (IOException ignore) {
                // プロセス停止時の読み取り失敗は無視する
            }
            return;
        }
        byte[] buffer = new byte[4096];
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        boolean lastWasCarriageReturn = false;
        try (input) {
            int read;
            while ((read = input.read(buffer)) >= 0) {
                output.write(buffer, 0, read);
                for (int i = 0; i < read; i++) {
                    byte value = buffer[i];
                    if (value == '\r') {
                        // 進捗表示などの CR 区切りも1行として表示する（改修）
                        if (line.size() > 0) {
                            emitLine(line, standardError, listener);
                        }
                        lastWasCarriageReturn = true;
                    } else if (value == '\n') {
                        if (!lastWasCarriageReturn) {
                            emitLine(line, standardError, listener);
                        }
                        lastWasCarriageReturn = false;
                    } else {
                        line.write(value);
                        lastWasCarriageReturn = false;
                    }
                }
            }
            if (line.size() > 0) {
                emitLine(line, standardError, listener);
            }
        } catch (IOException ignore) {
            // プロセス停止時の読み取り失敗は無視する
        }
    }

    private static void emitLine(ByteArrayOutputStream line, boolean standardError,
            AiOutputListener listener) {
        String text = decode(line.toByteArray());
        line.reset();
        listener.onOutput(standardError, text);
    }

    private static void joinQuietly(Thread thread) {
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * UTF-8 を優先し、不正なバイト列なら OS の既定文字コードで読む（改修）。
     *
     * <p>JDK 18 以降 {@link Charset#defaultCharset()} は UTF-8 のため、
     * これだけでは Windows のシェルやツールが出力する日本語（CP932）が
     * 文字化けする。JVM のネイティブ文字コード（{@code native.encoding}）へ
     * フォールバックする。</p>
     */
    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, nativeCharset());
        }
    }

    /** JVM が動いている OS のネイティブ文字コード（取得できなければ UTF-8）。 */
    private static Charset nativeCharset() {
        for (String key : List.of("native.encoding", "sun.jnu.encoding")) {
            String name = System.getProperty(key);
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                return Charset.forName(name);
            } catch (RuntimeException ignore) {
                // 不正な文字コード名は無視する
            }
        }
        return StandardCharsets.UTF_8;
    }

    /**
     * AIエージェントの起動コードを事前に検証する（改修）。
     *
     * <p>Ollama は先頭のトークンの後ろにサブコマンド（{@code run}・{@code launch} など）
     * が必要。{@code ollama --model ...} のようにサブコマンドを省略すると、アプリが
     * 末尾へ付ける PDF パスをサブコマンドとして解釈してしまう。実行前に検出して、
     * 正しい形式を案内する。</p>
     */
    static void validateAgentCommand(String command) throws AiReviewException {
        List<String> tokens = tokenize(command == null ? "" : command);
        if (tokens.isEmpty() || !"ollama".equals(executableName(tokens.get(0)))) {
            return;
        }
        if (tokens.size() == 1) {
            throw new AiReviewException(ollamaLaunchHint());
        }
        String second = tokens.get(1);
        String lower = second.toLowerCase(Locale.ROOT);
        if (second.startsWith("-") || second.contains("{pdf}") || lower.endsWith(".pdf")) {
            throw new AiReviewException(ollamaLaunchHint());
        }
        // `ollama run <model>` は会話モデルを直接起動するだけで、ローカルファイルの
        // 読み取りや pdftotext の実行ができない。PDF パスをプロンプトとして渡しても
        // 会話文が返るだけで、TSV 形式の校正結果にはならない（改修）。
        if ("run".equals(lower)) {
            throw new AiReviewException(ollamaRunHint());
        }
    }

    /** Ollama の起動コード誤設定に対するユーザー向け説明（改修）。 */
    static String ollamaLaunchHint() {
        return "Ollama の起動コードが不正です。"
                + "「ollama --model ...」のようにサブコマンドを書かずに --model を指定すると、"
                + "開いている PDF のパスが Ollama のサブコマンドとして解釈され、"
                + "「unknown command \"...pdf\" for \"ollama\"」で失敗します。\n\n"
                + "Ollama のモデルで Claude Code を使う場合は、起動コードを\n"
                + "ollama launch claude --model <モデル名>\n"
                + "の形式に設定してください。\n"
                + "（例: ollama launch claude --model deepseek-v4.1-flash:cloud）\n\n"
                + "設定場所: 設定 → 設定 → AI タブの「設定」";
    }

    /** Ollama の `run`（会話モデル直接起動）に対するユーザー向け説明（改修）。 */
    static String ollamaRunHint() {
        return "Ollama の「run」は会話モデルを直接起動するため、"
                + "開いている PDF の読み取りや pdftotext の実行ができません。"
                + "PDF のパスがプロンプトとして渡され、会話文が返るだけで、"
                + "校正結果（TSV）にはなりません。\n\n"
                + "PDF 校正には、Ollama 経由で Claude Code を起動する\n"
                + "ollama launch claude --model <モデル名>\n"
                + "を使用してください。\n"
                + "（例: ollama launch claude --model deepseek-v4.1-flash:cloud）\n\n"
                + "独自のエージェントスクリプトを使う場合は、そのスクリプトが PDF を"
                + "読み取り、タブ区切りの校正結果を標準出力へ出してください。\n\n"
                + "設定場所: 設定 → 設定 → AI タブの「設定」";
    }

    /** Ollama のサブコマンド誤りと分かる診断メッセージへの補足（改修）。 */
    private static String launcherDiagnosticHint(String diagnostics) {
        if (diagnostics == null) {
            return "";
        }
        String lower = diagnostics.toLowerCase(Locale.ROOT);
        if (lower.contains("unknown command") && lower.contains("ollama")) {
            return "\n\n" + ollamaLaunchHint();
        }
        return "";
    }

    /** 認証切れなど、利用者が対処できる代表的なエラーへの補足（改修）。 */
    private static String authenticationHint(String diagnostics) {
        if (diagnostics.contains("No authentication information found")) {
            return "\n\nGitHub Copilot CLI の認証が必要です。"
                    + "ターミナルで `copilot login` を実行して認証してください。";
        }
        return "";
    }

    private static String tail(String text) {
        String stripped = text == null ? "" : text.strip();
        if (stripped.isEmpty()) {
            return "";
        }
        int start = Math.max(0, stripped.length() - 500);
        return "\n\n" + stripped.substring(start);
    }

    private static String messageOf(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank()
                ? e.getClass().getSimpleName() : message;
    }

    /** 実行中の AI エージェントを停止する（文書切り替え・中止・改修）。 */
    public void cancel() {
        Process process = running;
        if (process != null) {
            process.destroyForcibly();
        }
    }

    @Override
    public void close() {
        Process process = running;
        if (process != null) {
            process.destroyForcibly();
            running = null;
        }
        executor.shutdownNow();
    }
}
