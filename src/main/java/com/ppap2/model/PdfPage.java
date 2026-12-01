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

import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * PDFの1ページ。annotation のメモリモデルはここが真実の源。
 */
public final class PdfPage {

    private final PdfDocument owner;
    private final PDPage pdPage;
    private final ObservableList<PdfAnnotationObject> annotations = FXCollections.observableArrayList();
    /** モデル化対象外の annotation（Popup等）。保存時の温存対象。 */
    private final List<PDAnnotation> preservedAnnotations = new ArrayList<>();

    PdfPage(PdfDocument owner, PDPage pdPage) {
        this.owner = owner;
        this.pdPage = pdPage;
    }

    /** 既存PDPageを別文書から取り込む場合（ページ挿入コマンド用）。 */
    public PdfPage(PDPage pdPage) {
        this.owner = null;
        this.pdPage = pdPage;
    }

    public PdfDocument getOwner() {
        return owner;
    }

    public PDPage getPdPage() {
        return pdPage;
    }

    /** 0始まりのページインデックス。文書に未所属の場合は -1。 */
    public int getPageIndex() {
        return owner == null ? -1 : owner.indexOfPage(this);
    }

    /** CropBoxの幅（PDFポイント）。 */
    public float getWidth() {
        return pdPage.getCropBox().getWidth();
    }

    /** CropBoxの高さ（PDFポイント）。 */
    public float getHeight() {
        return pdPage.getCropBox().getHeight();
    }

    /** CropBoxの左下X座標（PDFユーザー空間）。 */
    public float getCropBoxX() {
        return pdPage.getCropBox().getLowerLeftX();
    }

    /** CropBoxの左下Y座標（PDFユーザー空間）。 */
    public float getCropBoxY() {
        return pdPage.getCropBox().getLowerLeftY();
    }

    public int getRotation() {
        return pdPage.getRotation();
    }

    private boolean isSideways() {
        int r = Math.floorMod(getRotation(), 360);
        return r == 90 || r == 270;
    }

    /** 画面表示上の幅（90/270度回転時は入れ替わる）。 */
    public float getDisplayWidth() {
        return isSideways() ? getHeight() : getWidth();
    }

    /** 画面表示上の高さ（90/270度回転時は入れ替わる）。 */
    public float getDisplayHeight() {
        return isSideways() ? getWidth() : getHeight();
    }

    public ObservableList<PdfAnnotationObject> getAnnotations() {
        return annotations;
    }

    /** モデル化しない annotation（Popup等）。保存時に変更せず残す。 */
    public List<PDAnnotation> getPreservedAnnotations() {
        return preservedAnnotations;
    }
}
