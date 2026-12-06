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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import org.junit.jupiter.api.Test;

/** コメントのアイコン種別と PDF 標準 /Name の対応（改修）。 */
class CommentIconTest {

    @Test
    void pdfNamesMatchPdfStandardConstants() {
        assertEquals(PDAnnotationText.NAME_COMMENT, CommentIcon.COMMENT.getPdfName());
        assertEquals(PDAnnotationText.NAME_KEY, CommentIcon.KEY.getPdfName());
        assertEquals(PDAnnotationText.NAME_NOTE, CommentIcon.NOTE.getPdfName());
        assertEquals(PDAnnotationText.NAME_HELP, CommentIcon.HELP.getPdfName());
        assertEquals(PDAnnotationText.NAME_NEW_PARAGRAPH,
                CommentIcon.NEW_PARAGRAPH.getPdfName());
        assertEquals(PDAnnotationText.NAME_PARAGRAPH, CommentIcon.PARAGRAPH.getPdfName());
        assertEquals(PDAnnotationText.NAME_INSERT, CommentIcon.INSERT.getPdfName());
    }

    @Test
    void fromPdfNameRestoresKnownValueAndFallsBackToComment() {
        assertEquals(CommentIcon.PARAGRAPH,
                CommentIcon.fromPdfName(PDAnnotationText.NAME_PARAGRAPH));
        assertEquals(CommentIcon.COMMENT, CommentIcon.fromPdfName(null));
        assertEquals(CommentIcon.COMMENT, CommentIcon.fromPdfName("Unknown"));
    }
}
