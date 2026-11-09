package com.ppap2.model;

/** 手書きストローク上の1点。座標は PDF ユーザー空間。 */
public final class InkPoint {

    private final double x;
    private final double y;
    /** 筆圧（0.0〜1.0。JavaFX公開APIに筆圧は無いため既定は固定値）。 */
    private final double pressure;

    public InkPoint(double x, double y, double pressure) {
        this.x = x;
        this.y = y;
        this.pressure = pressure;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getPressure() {
        return pressure;
    }
}
