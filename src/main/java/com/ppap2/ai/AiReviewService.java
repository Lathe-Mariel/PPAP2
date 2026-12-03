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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 設定された起動コードで AI エージェントを実行し、校正結果を受け取る（改修）。
 *
 * <p>起動コードは OS のシェルで実行する。{@code {pdf}} を開いている PDF の
 * 絶対パス（引用符付き）に置き換える。{@code {pdf}} が無い場合は末尾に
 * PDF のパスを追加するため、利用者は「AI エージェントの起動コマンド」だけを
 * 設定すればよい。{@code claude} / {@code ollama launch claude} の場合は、
 * 対話モードで止まらないよう非対話モード（{@code --yes -- -p "<prompt>"}）と
 * 校正プロンプトを自動で付ける。実行時には環境変数 {@code PPAP2_PDF}（PDFの絶対パス）、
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
        return CompletableFuture.supplyAsync(() -> {
            try {
                return run(agent, pdf, pageCount, listener);
            } catch (AiReviewException e) {
                throw new CompletionException(e);
            } catch (IOException | RuntimeException e) {
                throw new CompletionException(new AiReviewException(
                        "AIエージェントの実行に失敗しました: " + messageOf(e), e));
            }
        }, executor);
    }

    private AiReviewResult run(AiAgent agent, Path pdf, int pageCount,
            AiOutputListener listener)
            throws IOException, AiReviewException {
        if (agent == null || !agent.isConfigured()) {
            throw new AiReviewException("AIエージェントが設定されていません。");
        }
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
            String prompt = buildPrompt(pdf, pageCount, images);
            List<Path> extraDirs = images == null
                    ? List.of() : List.of(images.directory());
            String commandLine = buildCommandLine(
                    agent.command(), pdf, prompt, extraDirs, images == null);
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
                            + "（終了コード " + exitCode + "）。" + tail(diagnostics));
                }
                // 結果ファイルが書かれていればそちらを優先し、無ければ標準出力を使う
                byte[] result = Files.isRegularFile(resultFile)
                        && Files.size(resultFile) > 0
                        ? Files.readAllBytes(resultFile)
                        : stdout.toByteArray();
                // 画像モードでは正規化座標をページ表示サイズへ掛けて表示ポイントへ直す
                return AiReviewParser.parse(decode(result), pageCount,
                        images == null ? null : images.pageSizes());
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
        return buildPrompt(pdf, pageCount, null);
    }

    /**
     * 校正プロンプトを組み立てる（改修）。
     * {@code images} が null なら PDF テキスト（pdftotext）方式、非 null なら画像方式。
     */
    static String buildPrompt(Path pdf, int pageCount,
            AiPageImageRenderer.Images images) {
        if (images != null) {
            return buildImagePrompt(pdf, pageCount, images);
        }
        String path = pdf.toAbsolutePath().normalize().toString();
        return "You are a PDF proofreader. Proofread the PDF file at `" + path + "` ("
                + pageCount + " pages). "
                + "First run `pdftotext -bbox -enc UTF-8 <PDF path, quoted if it contains "
                + "spaces> -` to read the PDF with word coordinates. "
                + "If the output is too large, process one page at a time with "
                + "`-f PAGE -l PAGE`. If pdftotext is unavailable, use the Read tool. "
                + "The output contains word elements like "
                + "<word xMin=NUMBER yMin=NUMBER xMax=NUMBER yMax=NUMBER>text</word>. "
                + "These coordinates are already in the output coordinate system "
                + "(top-left origin, page rotation applied, 100% zoom, y increasing downward). "
                + "Use them as-is; the page element's width/height may be unrotated. "
                + "Find typos, omissions, inconsistent notation, and other proofreading issues. "
                + "Output ONLY TSV lines, one finding per line, with no header, no commentary, "
                + "and no Markdown code fences. Separate the six fields with actual TAB "
                + "characters: page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message. "
                + "page is 1-based. For x, y, width, height use x=xMin, y=yMin, "
                + "width=xMax-xMin, height=yMax-yMin from the word coordinates "
                + "(for a finding spanning several words, use the union of their boxes). "
                + "If there are no findings, output nothing.";
    }

    /** ページ画像を渡す場合の校正プロンプト（改修）。 */
    private static String buildImagePrompt(Path pdf, int pageCount,
            AiPageImageRenderer.Images images) {
        String directory = images.directory().toAbsolutePath().normalize().toString();
        String first = AiPageImageRenderer.fileName(1);
        String last = AiPageImageRenderer.fileName(images.pageCount());
        double scale = images.scale();
        return "You are a PDF proofreader. Proofread the PDF at `"
                + pdf.toAbsolutePath().normalize() + "` (" + pageCount + " pages). "
                + "Read the page images in the directory `" + directory + "`, "
                + "named from `" + first + "` to `" + last + "` "
                + "(page-0001.jpg is page 1, page-0002.jpg is page 2, and so on). "
                + "The images are rendered at " + Math.round(scale * 100)
                + "% zoom for readability. "
                + "Output x, y, width, height as normalized values from 0.0 to 1.0 "
                + "relative to the page image: x and width are fractions of the image "
                + "width; y and height are fractions of the image height "
                + "(for example, x=0.5 is the horizontal center). "
                + "The application converts them to PDF display points automatically. "
                + "Read every page image and proofread it. "
                + "Find typos, omissions, inconsistent notation, and other proofreading issues. "
                + "Output ONLY TSV lines, one finding per line, with no header, no commentary, "
                + "and no Markdown code fences. Separate the six fields with actual TAB "
                + "characters: page<TAB>x<TAB>y<TAB>width<TAB>height<TAB>message. "
                + "page is 1-based. If there are no findings, output nothing.";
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
        if (!directories.isEmpty() && !tokens.contains("--add-dir")) {
            built = built + " --add-dir";
            for (Path directory : directories) {
                built = built + " " + quote(directory.toString());
            }
        }
        return built;
    }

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

    private static ProcessBuilder newProcessBuilder(String commandLine) {
        if (isWindows()) {
            return new ProcessBuilder("cmd.exe", "/c", commandLine);
        }
        return new ProcessBuilder("/bin/sh", "-c", commandLine);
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

    /** UTF-8 を優先し、不正なバイト列なら OS の既定文字コードで読む。 */
    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.defaultCharset());
        }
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
