package com.ppap2.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;

/**
 * 手書きの直線補正（仕様11: 移動平均 + 端点シフト）の検証。
 */
class InkStrokeSmootherTest {

    @Test
    void shortStrokeIsReturnedAsIs() {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(0, 0, 0.5));
        stroke.addPoint(new InkPoint(5, 1, 0.5));
        assertSame(stroke, InkStrokeSmoother.smooth(stroke), "点数不足はそのまま返す");
    }

    @Test
    void straightStrokeIsKept() {
        InkStroke stroke = new InkStroke();
        for (int i = 0; i <= 20; i++) {
            stroke.addPoint(new InkPoint(i * 10, i * 5, 0.5));
        }
        assertSame(stroke, InkStrokeSmoother.smooth(stroke), "十分まっすぐなら補正しない");
    }

    @Test
    void jitterIsSmoothedAndEndpointsPreserved() {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(0, 0, 0.5));
        // x方向に進みつつ y に手ブレ（振幅3）を与える
        for (int i = 1; i <= 40; i++) {
            double jitter = (i % 2 == 0 ? 3 : -3);
            stroke.addPoint(new InkPoint(i, jitter, 0.5));
        }
        stroke.addPoint(new InkPoint(41, 0, 0.5));

        InkStroke smoothed = InkStrokeSmoother.smooth(stroke);

        assertNotSame(stroke, smoothed);
        assertEquals(stroke.getPoints().size(), smoothed.getPoints().size());
        // 端点シフト: 始点・終点は元の位置のまま
        InkPoint firstIn = stroke.getPoints().get(0);
        InkPoint firstOut = smoothed.getPoints().get(0);
        assertEquals(firstIn.getX(), firstOut.getX(), 0.001);
        assertEquals(firstIn.getY(), firstOut.getY(), 0.001);
        InkPoint lastIn = stroke.getPoints().get(stroke.getPoints().size() - 1);
        InkPoint lastOut = smoothed.getPoints().get(smoothed.getPoints().size() - 1);
        assertEquals(lastIn.getX(), lastOut.getX(), 0.001);
        assertEquals(lastIn.getY(), lastOut.getY(), 0.001);
        // 中間点は平滑化されている（±3の手ブレが1以内へ縮む）
        InkPoint mid = smoothed.getPoints().get(20);
        assertEquals(0, mid.getY(), 1.0, "手ブレは移動平均で縮む");
    }
}
