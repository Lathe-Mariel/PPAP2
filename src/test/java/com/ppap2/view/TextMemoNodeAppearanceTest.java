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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfAnnotationReader;
import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.image.ImageView;
import javafx.scene.text.Text;

/**
 * テキストメモの appearance stream 表示（改修）を検証する。
 *
 * <p>未編集のテキストメモは Acrobat と同じ appearance 画像を表示し、
 * 移動では画像を維持、本文変更では自前描画へ切り替わること。</p>
 */
class TextMemoNodeAppearanceTest {

    @TempDir
    Path tempDir;

    @Test
    void cleanMemoShowsAppearanceAndFallsBackOnTextChange() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("memo-ap.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationFreeText freeText = new PDAnnotationFreeText();
            freeText.setRectangle(new PDRectangle(100, 500, 120, 30));
            freeText.setContents("テスト");
            freeText.setDefaultAppearance("/Helv 10 Tf 0 0 1 rg");
            freeText.setAppearance(appearanceOf(doc, 120, 30));
            doc.getPdDocument().getPage(0).getAnnotations().add(freeText);

            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = findMemo(doc);
            TextMemoNode node = new TextMemoNode(memo, doc.getPage(0));

            ImageView appearance = findChild(node, ImageView.class);
            Text text = findChild(node, Text.class);
            assertNotNull(appearance.getImage(), "appearance画像が生成される");
            assertTrue(appearance.isVisible(), "未編集はappearance画像を表示する");
            assertFalse(text.isVisible(), "appearance画像表示中は本文Textを隠す");

            // 移動（位置のみ）では appearance 画像を維持する
            memo.translate(10, 10);
            node.updateView();
            assertTrue(appearance.isVisible(), "移動してもappearance画像のまま");
            assertFalse(text.isVisible());

            // 本文変更では自前描画へ切り替える
            memo.setText("変更後の本文");
            node.updateView();
            assertFalse(appearance.isVisible(), "本文変更後は自前描画へ切り替わる");
            assertTrue(text.isVisible());
        }
    }

    private static PDAppearanceDictionary appearanceOf(PdfDocument doc, float w, float h)
            throws IOException {
        PDAppearanceStream stream = new PDAppearanceStream(doc.getPdDocument());
        stream.setBBox(new PDRectangle(w, h));
        try (PDPageContentStream cs = new PDPageContentStream(doc.getPdDocument(), stream)) {
            cs.addRect(2, 2, w - 4, h - 4);
            cs.fill();
        }
        PDAppearanceDictionary appearance = new PDAppearanceDictionary();
        appearance.setNormalAppearance(stream);
        return appearance;
    }

    private static TextMemoAnnotation findMemo(PdfDocument doc) {
        for (PdfAnnotationObject model : doc.getPage(0).getAnnotations()) {
            if (model instanceof TextMemoAnnotation memo) {
                return memo;
            }
        }
        throw new AssertionError("TextMemoAnnotation が見つからない");
    }

    private static <T extends Node> T findChild(TextMemoNode node, Class<T> type) {
        Group content = (Group) node.getChildrenUnmodifiable().get(0);
        for (Node child : content.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
        }
        throw new AssertionError(type.getSimpleName() + " が見つからない");
    }
}
