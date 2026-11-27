package ru.litevna.litevna.model;

//** Одна точка сканирования: частота + S11/S21 (комплексные) и производные величины. */
public class Point {

    public final double freqHz, s11re, s11im, s21re, s21im;

    public Point(double freqHz, double s11re, double s11im, double s21re, double s21im) {
        this.freqHz = freqHz;
        this.s11re = s11re;
        this.s11im = s11im;
        this.s21re = s21re;
        this.s21im = s21im;
    }

    private boolean hasS11() {
        return !Double.isNaN(s11re) && !Double.isNaN(s11im);
    }

    public double gammaMag() {
        return hasS11() ? Math.hypot(s11re, s11im) : Double.NaN;
    }

    /** КСВ = (1 + |Г|) / (1 - |Г|). NaN, если S11 нет или |Г| близок к 1. */
    public double swr() {
        double g = gammaMag();
        if (Double.isNaN(g) || g >= 0.99999) return Double.NaN;
        return (1 + g) / (1 - g);
    }

    /** Обратные потери, дБ. */
    public double rlDb() {
        double g = gammaMag();
        return Double.isNaN(g) ? Double.NaN : 20 * Math.log10(Math.max(g, 1e-6));
    }

    public double r() { return z(0); }
    public double x() { return z(1); }

    /** Z = Z0 * (1 + Г) / (1 - Г), Z0 = 50 Ом. index 0 — R, 1 — X. */
    private double z(int index) {
        if (!hasS11()) return Double.NaN;
        double d = (1 - s11re) * (1 - s11re) + s11im * s11im;
        if (d < 1e-12) return Double.NaN;
        if (index == 0) return 50 * (1 - s11re * s11re - s11im * s11im) / d;
        return 100 * s11im / d;
    }

    /** S21 в дБ. */
    public double s21db() {
        if (Double.isNaN(s21re) || Double.isNaN(s21im)) return Double.NaN;
        return 20 * Math.log10(Math.max(Math.hypot(s21re, s21im), 1e-6));
    }
}