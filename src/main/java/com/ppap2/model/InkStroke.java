package com.ppap2.model;

import java.util.ArrayList;
import java.util.List;

/** 手書きの1ストローク（点列）。 */
public final class InkStroke {

    private final List<InkPoint> points = new ArrayList<>();

    public void addPoint(InkPoint point) {
        points.add(point);
    }

    public List<InkPoint> getPoints() {
        return points;
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }

    public int size() {
        return points.size();
    }
}
