package ru.litevna.litevna.protocols;

import ru.litevna.litevna.connection.VnaConnection;
import ru.litevna.litevna.model.SweepData;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Бинарный протокол прошивок DiSlord (NanoVNA-D / LiteVNA):
 *  - 0x20 — включить бинарный режим (консольное эхо и приглашение отключаются),
 *  - 0x10 — скан: u32 start, u32 stop, u16 points (LE),
 *  - ответ: points пакетов: u32 частота + 4 float32 LE (S11 re/im, S21 re/im),
 *  - 0x21 — вернуться в консольный режим.
 *
 * Раскладка пакета в разных версиях прошивки отличается (20 или 32 байта),
 * поэтому формат определяется автоматически: частота первой точки обязана
 * совпасть со start.
 */
public class BinaryProtocol {

    private final VnaConnection vna;
    private int packetLen = 20;

    public BinaryProtocol(VnaConnection vna) {
        this.vna = vna;
    }

    public SweepData scan(long start, long stop, int points) throws IOException {
        vna.drainInput();
        vna.writeBytes(new byte[]{0x20}); // включить бинарный режим
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                byte[] cmd = new byte[11]; // cmd + start + stop + points
                cmd[0] = 0x10;
                putU32(cmd, 1, start);
                putU32(cmd, 5, stop);
                putU16(cmd, 9, points);
                vna.writeBytes(cmd);

                byte[] data = vna.readBytes(points * packetLen);
                long f0 = getU32(data, 0);
                if (f0 == start) return parse(data, start, stop, points);

                packetLen = 32; // другая раскладка пакета — пробуем ещё раз
                vna.drainInput();
            }
            throw new IOException("не удалось распознать формат бинарных пакетов");
        } finally {
            vna.writeBytes(new byte[]{0x21}); // вернуться в консольный режим
            vna.drainInput();
        }
    }

    private SweepData parse(byte[] data, long start, long stop, int points) {
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        double[] s11 = new double[2 * points];
        double[] s21 = new double[2 * points];
        for (int i = 0; i < points; i++) {
            bb.getInt(); // частота из пакета; сетку всё равно строим по start/stop
            s11[2 * i] = bb.getFloat();
            s11[2 * i + 1] = bb.getFloat();
            s21[2 * i] = bb.getFloat();
            s21[2 * i + 1] = bb.getFloat();
        }
        return SweepData.build(start, stop, points, s11, s21);
    }

    private static void putU32(byte[] b, int off, long v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >> 8);
        b[off + 2] = (byte) (v >> 16);
        b[off + 3] = (byte) (v >> 24);
    }

    private static void putU16(byte[] b, int off, int v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >> 8);
    }

    private static long getU32(byte[] b, int off) {
        return (b[off] & 0xFFL) | (b[off + 1] & 0xFFL) << 8
                | (b[off + 2] & 0xFFL) << 16 | (b[off + 3] & 0xFFL) << 24;
    }
}
