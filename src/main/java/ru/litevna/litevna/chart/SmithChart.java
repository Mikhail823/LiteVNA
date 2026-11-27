package ru.litevna.litevna.chart;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import ru.litevna.litevna.model.Point;

import java.util.List;

/** Диаграмма Смита: сетка, точки S11, маркер минимума КСВ и маркер выбранной частоты. */
public class SmithChart extends Canvas {

    private static final double[] R_GRID = {0.2, 0.5, 1, 2, 5};
    private static final double[] X_GRID = {0.2, 0.5, 1, 2, 5};

    public SmithChart(double size) {
        super(size, size);
    }

    public void draw(List<Point> pts) {
        draw(pts, Double.NaN);
    }

    public void draw(List<Point> pts, double markerFreqHz) {
        double w = getWidth(), h = getHeight();
        double cx = w / 2, cy = h / 2, R = Math.min(w, h) / 2 - 16;
        GraphicsContext g = getGraphicsContext2D();

        g.setFill(Color.web("#171b23"));
        g.fillRect(0, 0, w, h);

        g.setStroke(Color.web("#2e3a4d"));
        g.setLineWidth(1);
        for (double r : R_GRID) {
            double rr = R / (1 + r);
            g.strokeOval(cx + R * r / (1 + r) - rr, cy - rr, 2 * rr, 2 * rr);
        }
        g.save();
        g.beginPath();
        g.arc(cx - R, cy - R, 2 * R, 2 * R, 0, 360);
        g.clip();
        for (double x : X_GRID) {
            double rr = R / Math.abs(x);
            double px = cx + R;
            double py = cy - R / x;
            g.strokeOval(px - rr, py - rr, 2 * rr, 2 * rr);
        }
        g.restore();

        g.setStroke(Color.web("#5b6b85"));
        g.setLineWidth(1.4);
        g.strokeOval(cx - R, cy - R, 2 * R, 2 * R);
        g.strokeLine(cx - R, cy, cx + R, cy);

        g.setFont(javafx.scene.text.Font.font("Monospaced", 10));
        g.setFill(Color.web("#7f8ea8"));
        g.fillText("r=1", cx - 14, cy - 5);
        g.fillText("КЗ", cx + R - 22, cy - 5);
        g.fillText("ХХ", cx - R, cy - 5);

        if (pts == null || pts.isEmpty()) return;

        g.setStroke(Color.web("#4dd2ff"));
        g.setLineWidth(1.4);
        for (Point p : pts) {
            if (Double.isNaN(p.s11re) || Double.isNaN(p.s11im)) continue;
            double px = cx + p.s11re * R;
            double py = cy - p.s11im * R;
            g.strokeOval(px - 1.2, py - 1.2, 2.4, 2.4);
        }

        Point best = null;
        double bestSwr = Double.MAX_VALUE;
        for (Point p : pts) {
            double s = p.swr();
            if (!Double.isNaN(s) && s < bestSwr) { bestSwr = s; best = p; }
        }
        if (best != null) {
            double px = cx + best.s11re * R, py = cy - best.s11im * R;
            g.setStroke(Color.web("#ffd24d"));
            g.setLineWidth(1.6);
            g.strokeLine(px - 8, py, px + 8, py);
            g.strokeLine(px, py - 8, px, py + 8);
            g.fillText(String.format("%.3f МГц  КСВ %.2f", best.freqHz / 1e6, best.swr()),
                    Math.min(px + 10, w - 130), Math.max(py - 10, 14));
        }

        if (!Double.isNaN(markerFreqHz)) {
            Point near = nearest(pts, markerFreqHz);
            if (near != null && !Double.isNaN(near.s11re) && !Double.isNaN(near.s11im)) {
                double px = cx + near.s11re * R, py = cy - near.s11im * R;
                g.setStroke(Color.web("#ff5d5d"));
                g.setLineWidth(1.8);
                g.strokeLine(px - 7, py, px + 7, py);
                g.strokeLine(px, py - 7, px, py + 7);
            }
        }
    }

    private static Point nearest(List<Point> pts, double hz) {
        Point best = null;
        double bd = Double.MAX_VALUE;
        for (Point p : pts) {
            double dd = Math.abs(p.freqHz - hz);
            if (dd < bd) { bd = dd; best = p; }
        }
        return best;
    }
}
