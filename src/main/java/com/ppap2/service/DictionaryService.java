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

package com.ppap2.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.DictionaryEntry;
import com.ppap2.model.DictionaryHit;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SearchHit;

/**
 * NGワード辞書の読み込みと検出（改修: NGワード辞書対応）。
 *
 * <p>辞書は {@code dictionary} ディレクトリに置いた複数のテキストファイルで管理する。
 * 各ファイルの1行が1組で、行頭の単語が置き換え先、タブの後ろがNG単語である。</p>
 *
 * <p>検出はPDFの本文テキストを対象に、大文字小文字・全角半角を区別して行う。
 * 辞書の表記と完全に一致するNG単語だけを検出する。複数のNG単語が同じ位置で
 * 一致する場合は最長のものを採用し、NG単語ごとに出現回数と初出ページをまとめる。
 * 置き換えは行わない（ユーザーが手作業で行う）。</p>
 */
public final class DictionaryService {

    /** 辞書ファイルを置くディレクトリ名。 */
    public static final String DIRECTORY_NAME = "dictionary";

    /** 辞書ディレクトリを明示するシステムプロパティ（テスト・配布用）。 */
    public static final String DIRECTORY_PROPERTY = "ppap2.dictionary.dir";

    private static final Charset FALLBACK_CHARSET = Charset.forName("MS932");
    private static final String TEXT_EXTENSION = ".txt";

    private final TextRectangleExtractor extractor;

    /**
     * 辞書の読み込み結果。
     *
     * @param directory 読み込んだディレクトリ（見つからない場合は null）
     * @param files     読み込んだテキストファイル（ファイル名順）
     * @param entries   重複を除いた辞書の組（ファイル名順・行順）
     */
    public record LoadResult(Path directory, List<Path> files,
            List<DictionaryEntry> entries) {

        public LoadResult {
            files = files == null ? List.of() : List.copyOf(files);
            entries = entries == null ? List.of() : List.copyOf(entries);
        }

        /** 辞書ディレクトリが見つかったか。 */
        public boolean found() {
            return directory != null;
        }
    }

    public DictionaryService(TextRectangleExtractor extractor) {
        this.extractor = extractor;
    }

    /**
     * 既定の辞書ディレクトリから読み込む。
     *
     * @see #resolveDirectory()
     */
    public LoadResult load() {
        return load(resolveDirectory());
    }

    /** 指定ディレクトリの {@code *.txt} をすべて読み込む。 */
    public LoadResult load(Path directory) {
        if (directory == null || !Files.isDirectory(directory)) {
            return new LoadResult(null, List.of(), List.of());
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(DictionaryService::isTextFile)
                    .sorted()
                    .forEach(files::add);
        } catch (IOException e) {
            return new LoadResult(directory, List.of(), List.of());
        }
        // 同じNG単語は最初の1件を採用する（大文字小文字・全角半角は区別する）
        Map<String, DictionaryEntry> unique = new LinkedHashMap<>();
        for (Path file : files) {
            List<String> lines;
            try {
                lines = readLines(file);
            } catch (IOException e) {
                continue;
            }
            for (String line : lines) {
                DictionaryEntry entry = parse(line);
                if (entry == null) {
                    continue;
                }
                if (!entry.ngWord().isEmpty()) {
                    unique.putIfAbsent(entry.ngWord(), entry);
                }
            }
        }
        return new LoadResult(directory.toAbsolutePath().normalize(), files,
                new ArrayList<>(unique.values()));
    }

    /**
     * 既定の辞書ディレクトリを解決する。
     *
     * <p>次の順に探し、最初に見つかったディレクトリを返す（見つからなければ null）。</p>
     * <ol>
     *   <li>システムプロパティ {@code ppap2.dictionary.dir}</li>
     *   <li>カレントディレクトリの {@code dictionary}</li>
     *   <li>実行中JAR（またはクラス）の場所の {@code dictionary}</li>
     *   <li>実行中JARの1つ上の {@code dictionary}（dist から起動した場合）</li>
     *   <li>カレントディレクトリの1つ上の {@code dictionary}</li>
     * </ol>
     */
    public Path resolveDirectory() {
        String override = System.getProperty(DIRECTORY_PROPERTY);
        if (override != null && !override.isBlank()) {
            try {
                Path path = Path.of(override.strip());
                return Files.isDirectory(path)
                        ? path.toAbsolutePath().normalize() : null;
            } catch (InvalidPathException e) {
                return null;
            }
        }
        String userDir = System.getProperty("user.dir", ".");
        List<Path> candidates = new ArrayList<>();
        candidates.add(Path.of(userDir, DIRECTORY_NAME));
        Path codeSource = codeSourceDirectory();
        if (codeSource != null) {
            candidates.add(codeSource.resolve(DIRECTORY_NAME));
            Path parent = codeSource.getParent();
            if (parent != null) {
                candidates.add(parent.resolve(DIRECTORY_NAME));
            }
        }
        candidates.add(Path.of(userDir).resolve("..").resolve(DIRECTORY_NAME).normalize());
        for (Path candidate : candidates) {
            if (Files.isDirectory(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    /**
     * PDF全体からNG単語を検出する。
     *
     * @param doc    対象PDF
     * @param entries 辞書の組（空なら結果なし）
     * @return 初出順のNG単語一覧（一致箇所・出現回数・初出ページ付き）
     */
    public List<DictionaryHit> find(PdfDocument doc, List<DictionaryEntry> entries) {
        if (doc == null || entries == null || entries.isEmpty()) {
            return List.of();
        }
        Node root = buildTrie(entries);
        Map<DictionaryEntry, List<SearchHit>> occurrences = new LinkedHashMap<>();
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            scanPage(doc.getPage(pageIndex), pageIndex, root, occurrences);
        }
        List<DictionaryHit> hits = new ArrayList<>(occurrences.size());
        for (Map.Entry<DictionaryEntry, List<SearchHit>> found : occurrences.entrySet()) {
            hits.add(new DictionaryHit(found.getKey(), found.getValue()));
        }
        return hits;
    }

    // ------------------------------------------------------------- detection

    /** 1ページ分のテキストからNG単語を探し、一致箇所（ハイライト用）を集計する。 */
    private void scanPage(PdfPage page, int pageIndex, Node root,
            Map<DictionaryEntry, List<SearchHit>> occurrences) {
        List<Glyph> glyphs = extractor.getGlyphs(page);
        if (glyphs.isEmpty()) {
            return;
        }
        SearchText searchText = SearchText.of(glyphs);
        // 大文字小文字・全角半角を区別するため、本文も辞書もそのまま照合する
        String text = searchText.compact();
        int i = 0;
        while (i < text.length()) {
            Node node = root;
            Node best = null;
            int bestEnd = -1;
            for (int j = i; j < text.length(); j++) {
                node = node.next.get(text.charAt(j));
                if (node == null) {
                    break;
                }
                if (node.entry != null) {
                    // 同じ位置から始まる一致のうち最長を採用する
                    best = node;
                    bestEnd = j + 1;
                }
            }
            if (best == null) {
                i++;
                continue;
            }
            // ハイライト用に、一致位置を行ごとの表示空間矩形で保持する
            occurrences.computeIfAbsent(best.entry, key -> new ArrayList<>())
                    .add(new SearchHit(pageIndex, text.substring(i, bestEnd),
                            searchText.boundsByLine(i, bestEnd), "", ""));
            i = bestEnd;
        }
    }

    /** NG単語のトライ（最長一致の検出用・大文字小文字/全角半角を区別）。 */
    private static final class Node {
        private final Map<Character, Node> next = new HashMap<>();
        private DictionaryEntry entry;
    }

    private static Node buildTrie(List<DictionaryEntry> entries) {
        Node root = new Node();
        for (DictionaryEntry entry : entries) {
            if (entry == null || entry.ngWord().isEmpty()) {
                continue;
            }
            String key = entry.ngWord();
            Node node = root;
            for (int i = 0; i < key.length(); i++) {
                node = node.next.computeIfAbsent(key.charAt(i), c -> new Node());
            }
            if (node.entry == null) {
                node.entry = entry;
            }
        }
        return root;
    }

    // --------------------------------------------------------------- loading

    /** 1行を「置き換え単語・NG単語」に分解する。無効な行は null。 */
    private static DictionaryEntry parse(String line) {
        if (line == null) {
            return null;
        }
        String text = line.strip();
        if (text.isEmpty()) {
            return null;
        }
        String[] parts;
        if (text.indexOf('\t') >= 0) {
            parts = text.split("\t", -1);
        } else if (text.indexOf('　') >= 0) {
            // タブの代わりに全角空白で区切られた行も受け付ける
            parts = text.split("　", -1);
        } else {
            return null;
        }
        List<String> fields = new ArrayList<>(2);
        for (String part : parts) {
            String field = part.strip();
            if (!field.isEmpty()) {
                fields.add(field);
            }
        }
        if (fields.size() < 2) {
            return null;
        }
        return new DictionaryEntry(fields.get(0), fields.get(1));
    }

    private static boolean isTextFile(Path path) {
        Path name = path.getFileName();
        return name != null
                && name.toString().toLowerCase(java.util.Locale.ROOT)
                        .endsWith(TEXT_EXTENSION);
    }

    private static List<String> readLines(Path file) throws IOException {
        return decode(Files.readAllBytes(file)).lines().toList();
    }

    /** UTF-8（BOMあり可）を優先し、不正なバイト列は MS932 として読む。 */
    private static String decode(byte[] bytes) {
        String text = decodeStrict(bytes, StandardCharsets.UTF_8);
        if (text == null) {
            text = decodeStrict(bytes, FALLBACK_CHARSET);
        }
        if (text == null) {
            text = new String(bytes, StandardCharsets.UTF_8);
        }
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        return text;
    }

    private static String decodeStrict(byte[] bytes, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** 実行中のクラス／JAR があるディレクトリ（取得できなければ null）。 */
    private static Path codeSourceDirectory() {
        try {
            var location = DictionaryService.class.getProtectionDomain()
                    .getCodeSource().getLocation();
            if (location == null) {
                return null;
            }
            Path path = Path.of(location.toURI());
            return Files.isDirectory(path) ? path : path.getParent();
        } catch (Exception e) {
            return null;
        }
    }
}
