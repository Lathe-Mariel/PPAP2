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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * 改行を無視する文字列一致（改修）を検証する。
 */
class TextMatcherTest {

    @Test
    void newlineInsideWordStillMatches() {
        TextMatcher.Span span = TextMatcher.indexOf("Open\nAI", "OpenAI", 0);
        assertEquals(0, span.from());
        assertEquals(7, span.to(), "一致区間はワード内の改行を含む");
    }

    @Test
    void crlfAndMultipleNewlinesInsideWordStillMatch() {
        TextMatcher.Span span = TextMatcher.indexOf("xxOpen\r\n\nAIyy", "OpenAI", 0);
        assertEquals(2, span.from());
        assertEquals(11, span.to());
    }

    @Test
    void matchStartsAfterNewlineInText() {
        TextMatcher.Span span = TextMatcher.indexOf("foo\nOpenAI", "OpenAI", 0);
        assertEquals(4, span.from());
        assertEquals(10, span.to());
    }

    @Test
    void differentCharacterStillFails() {
        assertNull(TextMatcher.indexOf("Open AI", "OpenAI", 0),
                "改行以外の文字は読み飛ばさない");
        assertNull(TextMatcher.indexOf("OpenXAI", "OpenAI", 0));
    }

    @Test
    void matchAtReturnsExclusiveEnd() {
        assertEquals(7, TextMatcher.matchAt("Open\nAI", 0, "OpenAI"));
        assertEquals(-1, TextMatcher.matchAt("Open\nAI", 1, "OpenAI"));
    }

    @Test
    void stripNewlinesRemovesCrLfAndUnicodeSeparators() {
        assertEquals("OpenAI", TextMatcher.stripNewlines("Open\nAI"));
        assertEquals("OpenAI", TextMatcher.stripNewlines("Op\ren\nAI"));
        assertEquals("OpenAI", TextMatcher.stripNewlines("Open AI"));
        assertEquals("", TextMatcher.stripNewlines(null));
    }
}
