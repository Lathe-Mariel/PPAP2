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

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

/** AI校正の「画像で渡す」用ページ画像生成のテスト（改修）。 */
class AiPageImageRendererTest {

    @TempDir
    Path tempDir;

    @Test
    void rendersAllPagesAtConfiguredScaleAndCleansUp() throws Exception {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("pages.pdf"), 2);
        AiPageImageRenderer.Images images = AiPageImageRenderer.render(pdf);
        Path directory = images.directory();
        try {
            assertEquals(2, images.pageCount());
            assertEquals(2, images.pageSizes().size());
            assertEquals(AiPageImageRenderer.SCALE, images.scale(), 1e-9);

            Path first = directory.resolve(AiPageImageRenderer.fileName(1));
            Path second = directory.resolve(AiPageImageRenderer.fileName(2));
            assertTrue(Files.isRegularFile(first));
            assertTrue(Files.isRegularFile(second));
            assertTrue(Files.size(first) > 0);

            try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
                PdfPage page = doc.getPage(0);
                BufferedImage image = ImageIO.read(first.toFile());
                assertEquals(page.getDisplayWidth(),
                        images.pageSizes().get(0).getWidth(), 0.01);
                assertEquals(page.getDisplayHeight(),
                        images.pageSizes().get(0).getHeight(), 0.01);
                // PDFRenderer はページ寸法×倍率を切り捨てるため ±1px を許容する
                assertEquals(page.getDisplayWidth() * AiPageImageRenderer.SCALE,
                        image.getWidth(), 1.0);
                assertEquals(page.getDisplayHeight() * AiPageImageRenderer.SCALE,
                        image.getHeight(), 1.0);
            }
        } finally {
            images.close();
        }
        assertFalse(Files.exists(directory), "一時画像ディレクトリが削除される");
    }
}
