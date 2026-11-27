package ru.litevna.litevna.tdr;

import ru.litevna.litevna.model.SweepData;

/** TDR по S11: обратное преобразование Фурье даёт отклик во времени. */
public final class TdrEngine {

    /** Результат: профили отражения по расстоянию и главный пик. */
    public static final class Result {
        public final double[] distances; // м
        public final double[] magnitude; // отн. ед.
        public final double peakDistance; // м — главный пик (конец кабеля / обрыв / КЗ)
        public final double velocityFactor;

        Result(double[] dist, double[] mag, double peak, double vf) {
            distances = dist;
            magnitude = mag;
            peakDistance = peak;
            velocityFactor = vf;
        }
    }

    private static final double C = 299_792_458.0;

    /**
     * vf — коэффициент укорочения кабеля (0.66 — типовой RG58/RG-6 с ПВХ,
     * 0.70–0.82 — вспененный диэлектрик, 1.0 — воздух).
     */
    public static Result compute(SweepData d, double vf) {
        int m = d.list.size();
        if (m < 16) return null;
        double span = d.list.get(m - 1).freqHz - d.list.get(0).freqHz;
        if (span <= 0) return null;
        double df = span / (m - 1);

        // Дополняем нулями до 4096 точек — шаг по времени 1/(N*df)
        int n = 4096;
        double[] re = new double[n], im = new double[n];
        for (int i = 0; i < m; i++) {
            // окно Хэмминга гасит боковые лепестки, иначе «призраки» на кратных длинах
            double w = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / (m - 1));
            re[i] = d.list.get(i).s11re * w;
            im[i] = d.list.get(i).s11im * w;
        }
        ifft(re, im);

        double binTime = 1.0 / (n * df);
        double v = C * vf;
        int half = n / 2;
        double[] dist = new double[half], mag = new double[half];
        double peak = 0;
        int peakIdx = 0;
        for (int k = 0; k < half; k++) {
            dist[k] = v * binTime * k / 2; // деление на 2: сигнал идёт «туда и обратно»
            mag[k] = Math.hypot(re[k], im[k]);
            if (mag[k] > peak) { peak = mag[k]; peakIdx = k; }
        }
        return new Result(dist, mag, dist[peakIdx], vf);
    }

    private static void ifft(double[] re, double[] im) {
        for (int i = 0; i < re.length; i++) im[i] = -im[i];
        fft(re, im);
        for (int i = 0; i < re.length; i++) {
            re[i] /= re.length;
            im[i] = -im[i] / re.length;
        }
    }

    /** Итеративное БПФ по основанию 2 (длина — степень двойки). */
    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double tr = re[i]; re[i] = re[j]; re[j] = tr;
                double ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wRe = Math.cos(ang), wIm = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double curRe = 1, curIm = 0;
                for (int k = 0; k < len / 2; k++) {
                    double uRe = re[i + k], uIm = im[i + k];
                    int p = i + k + len / 2;
                    double vRe = re[p] * curRe - im[p] * curIm;
                    double vIm = re[p] * curIm + im[p] * curRe;
                    re[i + k] = uRe + vRe; im[i + k] = uIm + vIm;
                    re[p] = uRe - vRe; im[p] = uIm - vIm;
                    double nextRe = curRe * wRe - curIm * wIm;
                    curIm = curRe * wIm + curIm * wRe;
                    curRe = nextRe;
                }
            }
        }
    }

    private TdrEngine() { }
}
