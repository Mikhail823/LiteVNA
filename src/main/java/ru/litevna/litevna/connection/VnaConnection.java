package ru.litevna.litevna.connection;

import com.fazecast.jSerialComm.SerialPort;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Обёртка над последовательным портом для консольного протокола NanoVNA/LiteVNA.
 * Сеанс: отправили команду — прибор печатает ответ и приглашение "ch> ".
 * Дополнительно есть «сырой» режим для бинарного протокола (BinaryProtocol).
 */
public class VnaConnection {

    private SerialPort port;
    private BufferedReader reader;
    private OutputStream out;
    private String lastCmd = "";

    public void open(String portName) throws IOException {
        port = SerialPort.getCommPort(portName);
        port.setBaudRate(115200);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 30000, 0);
        if (!port.openPort())
            throw new IOException("Не удалось открыть порт " + portName + " (занят другим приложением?)");
        out = port.getOutputStream();
        reader = new BufferedReader(new InputStreamReader(port.getInputStream(), StandardCharsets.US_ASCII));
        cmd(""); // приветственное приглашение + очистка входного буфера
    }

    public boolean isOpen() {
        return port != null && port.isOpen();
    }

    public void close() {
        try { if (reader != null) reader.close(); } catch (IOException ignored) { }
        try { if (out != null) out.close(); } catch (IOException ignored) { }
        if (port != null) port.closePort();
        port = null;
        reader = null;
        out = null;
    }

    /** Отправляет команду и читает ответ до приглашения "ch> ". */
    public synchronized List<String> cmd(String command) throws IOException {
        if (!isOpen()) throw new IOException("Порт не открыт");
        lastCmd = command;
        out.write((command + "\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        return readResponse();
    }

    private List<String> readResponse() throws IOException {
        StringBuilder sb = new StringBuilder();
        while (true) {
            int c = reader.read();
            if (c == -1)
                throw new IOException("Нет ответа от прибора (таймаут или отключение)");
            sb.append((char) c);
            int len = sb.length();
            if (len >= 4 && sb.charAt(len - 1) == ' ' && sb.charAt(len - 2) == '>'
                    && sb.charAt(len - 3) == 'h' && sb.charAt(len - 4) == 'c')
                break; // доехали до "ch> "
        }
        List<String> lines = new ArrayList<>();
        for (String raw : sb.toString().split("\r\n")) {
            String t = raw.trim();
            if (t.isEmpty()) continue;
            if (t.equals(lastCmd)) continue;           // эхо команды
            if (t.startsWith("ch>")) t = t.substring(3).trim();
            if (!t.isEmpty()) lines.add(t);
        }
        return lines;
    }

    // ---------- «сырой» режим для бинарного протокола ----------

    /** Пишет байты в порт без эха и приглашений. */
    public void writeBytes(byte[] b) throws IOException {
        if (!isOpen()) throw new IOException("Порт не открыт");
        out.write(b);
        out.flush();
    }

    /** Читает ровно len байтов (блокируя, до таймаута порта). */
    public byte[] readBytes(int len) throws IOException {
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int r = port.getInputStream().read(buf, off, len - off);
            if (r < 0) throw new IOException("Соединение закрыто во время чтения бинарных данных");
            off += r;
        }
        return buf;
    }

    /** Сбрасывает всё, что накопилось в буферах (перед переключением режимов). */
    public void drainInput() {
        try {
            while (reader != null && reader.ready()) reader.read();
        } catch (IOException ignored) { }
    }
}