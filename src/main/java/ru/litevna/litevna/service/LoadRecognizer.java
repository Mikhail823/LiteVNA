package ru.litevna.litevna.service;

import ru.litevna.litevna.model.Point;

import java.util.Locale;

/**
 * Определение типа нагрузки по импедансу в точке маркера.
 * Логика: |Г| ≈ 1 с Г ≈ +1 — обрыв, Г ≈ −1 — КЗ; далее по X:
 * X ≈ 0 — резистивная нагрузка (согласована, если R около 50 Ом),
 * X < 0 — ёмкость (C = 1 / 2πf|X|), X > 0 — индуктивность (L = X / 2πf).
 */
public final class LoadRecognizer {

    private LoadRecognizer() { }

    public static String describe(Point p) {
        if (p == null) return "Нет данных";

        double g = p.gammaMag();
        if (Double.isNaN(g)) return "Нет достоверных данных S11";

        // Крайние случаи лучше ловить по коэффициенту отражения:
        // около +1 — обрыв, около −1 — короткое замыкание
        if (g >= 0.98)
            return p.s11re >= 0
                    ? String.format(Locale.US, "ОБРЫВ (|Г| %.3f, Z огромно)", g)
                    : String.format(Locale.US, "КОРОТКОЕ ЗАМЫКАНИЕ (|Г| %.3f, Z ≈ 0)", g);

        double r = p.r(), x = p.x();
        if (Double.isNaN(r) || Double.isNaN(x))
            return String.format(Locale.US, "Крайний случай: |Г| %.3f (Z не вычисляется)", g);

        double f = p.freqHz;
        boolean xSmall = Math.abs(x) <= 2.0;
        boolean near50 = Math.abs(r - 50.0) <= 5.0;

        if (xSmall && near50)
            return String.format(Locale.US, "СОГЛАСОВАНА: ~50 Ом (R %.1f, X %.1f)", r, x);
        if (xSmall)
            return String.format(Locale.US, "Резистивная: R %.1f Ом, реактивность мала", r);

        if (x < 0) {
            double cPf = 1e12 / (2 * Math.PI * f * Math.abs(x));
            return String.format(Locale.US, "ЁМКОСТЬ: C ≈ %.1f пФ (R %.1f Ом, X %.1f Ом)", cPf, r, x);
        }
        double lNh = 1e9 * x / (2 * Math.PI * f);
        return String.format(Locale.US, "ИНДУКТИВНОСТЬ: L ≈ %.1f нГн (R %.1f Ом, X %.1f Ом)", lNh, r, x);
    }
}