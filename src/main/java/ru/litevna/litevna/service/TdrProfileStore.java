package ru.litevna.litevna.service;

import ru.litevna.litevna.model.SweepData;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Сохранение и загрузка TDR-профилей: диапазон, коэффициент укорочения
 * и массив S11. Формат — простой текст, читаемый блокнотом:
 *
 *   #litevna-tdr-1
 *   #vf=0.66
 *   #startHz=1000000
 *   #stopHz=200000000
 *   #points=201
 *   #s11=0.012,-0.003,0.014,-0.002,...   (пары re,im через запятую)
 */
public final class TdrProfileStore {

    private TdrProfileStore() { }

    public static final class Profile {
        public final long startHz, stopHz;
        public final int points;
        public final double vf;
        public final double[] s11;

        Profile(long startHz, long stopHz, int points, double vf, double[] s11) {
            this.startHz = startHz;
            this.stopHz = stopHz;
            this.points = points;
            this.vf = vf;
            this.s11 = s11;
        }
    }

    public static void save(File file, SweepData d, double vf) throws IOException {
        int n = d.list.size();
        StringBuilder sb = new StringBuilder("#litevna-tdr-1\n");
        sb.append("#vf=").append(vf).append('\n');
        sb.append("#startHz=").append(d.startHz).append('\n');
        sb.append("#stopHz=").append(d.stopHz).append('\n');
        sb.append("#points=").append(n).append('\n');
        StringBuilder data = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) data.append(',');
            data.append(String.format(java.util.Locale.US, "%.8g,%.8g",
                    d.list.get(i).s11re, d.list.get(i).s11im));
        }
        sb.append("#s11=").append(data).append('\n');

        try (BufferedWriter w = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            w.write(sb.toString());
        }
    }

    public static Profile load(File file) throws IOException {
        double vf = 0.66;
        long start = 0, stop = 0;
        int points = 0;
        double[] s11 = null;

        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (!line.startsWith("#") || line.startsWith("#litevna")) continue;
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String key = line.substring(1, eq).trim();
                String val = line.substring(eq + 1).trim();
                switch (key) {
                    case "vf" -> vf = Double.parseDouble(val.replace(',', '.'));
                    case "startHz" -> start = Long.parseLong(val);
                    case "stopHz" -> stop = Long.parseLong(val);
                    case "points" -> points = Integer.parseInt(val);
                    case "s11" -> s11 = parseS11(val);
                    default -> { }
                }
            }
        }

        if (s11 == null || points <= 1 || stop <= start)
            throw new IOException("Файл не похож на профиль LiteVNA (нет данных или неверные границы)");

        return new Profile(start, stop, points, vf, s11);
    }

    private static double[] parseS11(String val) {
        String[] parts = val.split(",");
        double[] out = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                out[i] = Double.NaN;
            }
        }
        return out;
    }
}
