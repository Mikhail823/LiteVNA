package ru.litevna.litevna.model;

import java.util.ArrayList;
import java.util.List;

/** Один полный скан: диапазон, число точек и список точек. */
public class SweepData {

    public final long startHz, stopHz;
    public final int points;
    public final List<Point> list = new ArrayList<>();

    private SweepData(long startHz, long stopHz, int points) {
        this.startHz = startHz;
        this.stopHz = stopHz;
        this.points = points;
    }

    /**
     * s11 и s21 — плоские массивы [re0, im0, re1, im1, ...] длиной 2*points.
     * Если канал не прочитан (null), в точках будут NaN — графики и расчёты это переживают.
     */
    public static SweepData build(long start, long stop, int n, double[] s11, double[] s21) {
        SweepData d = new SweepData(start, stop, n);
        for (int i = 0; i < n; i++) {
            double f = start + (stop - start) * i / (double) (n - 1);
            d.list.add(new Point(f,
                    s11 != null && s11.length >= 2 * (i + 1) ? s11[2 * i]     : Double.NaN,
                    s11 != null && s11.length >= 2 * (i + 1) ? s11[2 * i + 1] : Double.NaN,
                    s21 != null && s21.length >= 2 * (i + 1) ? s21[2 * i]     : Double.NaN,
                    s21 != null && s21.length >= 2 * (i + 1) ? s21[2 * i + 1] : Double.NaN));
        }
        return d;
    }

    /** Точка с минимальным КСВ (маркер резонанса антенны). */
    public Point best() {
        Point best = null;
        double b = Double.MAX_VALUE;
        for (Point p : list) {
            double s = p.swr();
            if (!Double.isNaN(s) && s < b) { b = s; best = p; }
        }
        return best;
    }
}
