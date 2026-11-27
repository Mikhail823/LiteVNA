package ru.litevna.litevna;

import com.fazecast.jSerialComm.SerialPort;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.text.Font;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import ru.litevna.litevna.chart.SmithChart;
import ru.litevna.litevna.connection.VnaConnection;
import ru.litevna.litevna.model.Point;
import ru.litevna.litevna.model.SweepData;
import ru.litevna.litevna.protocols.BinaryProtocol;
import ru.litevna.litevna.service.LoadRecognizer;
import ru.litevna.litevna.service.TdrProfileStore;
import ru.litevna.litevna.tdr.TdrEngine;

import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;

public class App extends Application {

    private static final int[] POINTS = {51, 101, 201, 401};

    /** Справочник коэффициентов укорочения типовых кабелей. */
    private static final Map<String, Double> CABLES = new LinkedHashMap<>();
    static {
        CABLES.put("RG-58 / RG-6 (сплошной ПЭ) — 0.66", 0.66);
        CABLES.put("RG-174 (тонкий) — 0.66", 0.66);
        CABLES.put("Тефлон (PTFE) — 0.70", 0.70);
        CABLES.put("Вспененный полиэтилен — 0.80", 0.80);
        CABLES.put("Вспененный тефлон — 0.83", 0.83);
        CABLES.put("Воздушный диэлектрик — 0.92", 0.92);
    }

    private Stage stage;
    private final VnaConnection vna = new VnaConnection();
    private BinaryProtocol binary;
    private volatile boolean continuous;
    private volatile boolean scanning;
    private SweepData last;
    private Double markerFreq;        // выбранная кликом частота, Гц (null — нет маркера)
    private double swrYMax = 5;

    private ComboBox<String> cbPort;
    private Button btnConnect;
    private TextField tfStart, tfStop, tfVf, tfLen;
    private CheckBox cbBinary;
    private ComboBox<Integer> cbPoints;
    private ComboBox<String> cbBandwidth, cbPower, cbCable;
    private ToggleButton btnCont;
    private Label lblMarker, lblLoad, lblTdr, lblSummary;
    private TextArea logArea;
    private SmithChart smith;
    private final XYChart.Series<Number, Number> swrSeries = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> s21Series = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> tdrSeries = new XYChart.Series<>();
    private final XYChart.Data<Number, Number> markerSwr = new XYChart.Data<>(0, 0);
    private final XYChart.Data<Number, Number> markerS21 = new XYChart.Data<>(0, 0);
    private NumberAxis swrX, swrY, s21X, s21Y, tdrX, tdrY;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        binary = new BinaryProtocol(vna);
        markerSwr.setNode(new Circle(4, Color.web("#ff5d5d")));
        markerS21.setNode(new Circle(4, Color.web("#ff5d5d")));

        stage.setTitle("LiteVNA64 — панель управления");

        // ---------- панель управления ----------
        cbPort = new ComboBox<>();
        cbPort.setPrefWidth(260);
        Button btnRefresh = button("Обновить", e -> refreshPorts());
        btnConnect = button("Подключить", e -> toggleConnect());

        tfStart = new TextField("1");
        tfStop = new TextField("200");
        tfStart.setPrefWidth(80);
        tfStop.setPrefWidth(80);
        cbPoints = new ComboBox<>(FXCollections.observableArrayList(51, 101, 201, 401));
        cbPoints.getSelectionModel().select(Integer.valueOf(101));
        cbBandwidth = new ComboBox<>(FXCollections.observableArrayList("0 (быстро)", "1", "2", "3", "4 (точно)"));
        cbBandwidth.getSelectionModel().select(1);
        cbPower = new ComboBox<>(FXCollections.observableArrayList("LO", "HI"));
        cbPower.getSelectionModel().select(0);
        cbBinary = new CheckBox("Бинарный протокол");
        cbBinary.setSelected(true);

        Button btnOnce = button("Измерить", e -> scanSingle());
        btnCont = new ToggleButton("Непрерывно");
        btnCont.setOnAction(e -> toggleContinuous());

        GridPane top = new GridPane();
        top.setHgap(10);
        top.setVgap(6);
        top.setPadding(new Insets(10));
        top.add(new Label("Порт:"), 0, 0);
        top.add(new HBox(6, cbPort, btnRefresh, btnConnect), 1, 0);
        top.add(new Label("Диапазон, МГц:"), 0, 1);
        top.add(new HBox(6, tfStart, new Label("—"), tfStop,
                new Label("точек:"), cbPoints, cbBinary), 1, 1);
        HBox run = new HBox(10, btnOnce, btnCont,
                new Label("Полоса ПЧ:"), cbBandwidth, new Label("Мощность:"), cbPower);
        run.setAlignment(Pos.CENTER_LEFT);
        top.add(run, 1, 2);

        // ---------- маркер ----------
        lblMarker = new Label("Нет данных — подключитесь и запустите измерение");
        lblMarker.setFont(Font.font("Monospaced", 13));
        lblMarker.setPadding(new Insets(4, 10, 0, 10));
        lblLoad = new Label("");
        lblLoad.setFont(Font.font("Monospaced", 13));
        lblLoad.setTextFill(Color.web("#ffd24d"));
        lblLoad.setPadding(new Insets(0, 10, 0, 10));
        lblSummary = new Label("");
        lblSummary.setFont(Font.font("Monospaced", 12));
        lblSummary.setTextFill(Color.web("#7fe0a0"));
        lblSummary.setPadding(new Insets(0, 10, 4, 10));
        lblSummary.setWrapText(true);

        // ---------- графики ----------
        swrX = new NumberAxis("Частота, МГц", 1, 200, 10);
        swrY = new NumberAxis("КСВ", 1, 5, 0.5);
        LineChart<Number, Number> swrChart = new LineChart<>(swrX, swrY);
        swrChart.setCreateSymbols(false);
        swrChart.setLegendVisible(false);
        swrChart.setTitle("S11 — КСВ (клик — поставить маркер)");
        swrSeries.setName("КСВ");
        swrChart.getData().add(swrSeries);

        s21X = new NumberAxis("Частота, МГц", 1, 200, 10);
        s21Y = new NumberAxis("S21, дБ", -40, 10, 5);
        LineChart<Number, Number> s21Chart = new LineChart<>(s21X, s21Y);
        s21Chart.setCreateSymbols(false);
        s21Chart.setLegendVisible(false);
        s21Chart.setTitle("S21 — прохождение, дБ");
        s21Series.setName("S21");
        s21Chart.getData().add(s21Series);

        installClick(swrChart, swrX);
        installClick(s21Chart, s21X);

        smith = new SmithChart(430);

        // ---------- TDR ----------
        cbCable = new ComboBox<>(FXCollections.observableArrayList(CABLES.keySet()));
        cbCable.getItems().add("Свой коэффициент…");
        cbCable.setPrefWidth(320);
        cbCable.getSelectionModel().selectFirst();
        cbCable.setOnAction(e -> {
            String sel = cbCable.getValue();
            Double vf = CABLES.get(sel);
            if (vf != null) {
                tfLen.setText(""); // выбрали кабель из списка — длина больше не нужна
                tfVf.setText(String.valueOf(vf));
                if (last != null) updateTdr(last);
            }
        });

        tfVf = new TextField("0.66");
        tfVf.setPrefWidth(60);
        tfLen = new TextField();
        tfLen.setPrefWidth(70);
        tfLen.setPromptText("напр. 5.0");
        Button btnTdr = button("Пересчитать", e -> {
            if (last != null) updateTdr(last);
        });
        Button btnSaveProfile = button("Сохранить профиль…", e -> saveProfile());
        Button btnLoadProfile = button("Загрузить профиль…", e -> loadProfile());

        lblTdr = new Label("Нет данных");
        lblTdr.setFont(Font.font("Monospaced", 13));
        tdrX = new NumberAxis("Расстояние, м", 0, 10, 1);
        tdrY = new NumberAxis("|отражение|", 0, 1, 0.1);
        LineChart<Number, Number> tdrChart = new LineChart<>(tdrX, tdrY);
        tdrChart.setCreateSymbols(false);
        tdrChart.setLegendVisible(false);
        tdrChart.setTitle("TDR — рефлектограмма S11");
        tdrSeries.setName("TDR");
        tdrChart.getData().add(tdrSeries);

        // ---------- вкладки ----------
        TabPane tabs = new TabPane(
                new Tab("КСВ (S11)", swrChart),
                new Tab("S21", s21Chart),
                new Tab("Смит", smith),
                new Tab("TDR", new VBox(8,
                        new HBox(8,
                                new Label("Кабель:"), cbCable,
                                new Label("VF:"), tfVf,
                                new Label("или длина кабеля, м:"), tfLen, btnTdr),
                        new HBox(8, btnSaveProfile, btnLoadProfile,
                                new Label("Если указана длина — VF определяется автоматически")),
                        lblTdr,
                        tdrChart)));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        // ---------- журнал ----------
        logArea = new TextArea();
        logArea.setEditable(false);
        logArea.setFont(Font.font("Monospaced", 11));
        logArea.setPrefHeight(110);
        log("Программа запущена. Подключите LiteVNA64 по USB и выберите COM-порт.");

        // ---------- меню ----------
        MenuItem miS1p = new MenuItem("Сохранить S1P (S11)...");
        MenuItem miS2p = new MenuItem("Сохранить S2P (S11 + S21)...");
        miS1p.setOnAction(e -> saveTouchstone(false));
        miS2p.setOnAction(e -> saveTouchstone(true));

        MenuItem miInfo = new MenuItem("Инфо о приборе");
        miInfo.setOnAction(e -> runInBack(() -> {
            try {
                log("Прибор: " + String.join(" ", vna.cmd("info")));
            } catch (Exception ex) {
                log("Ошибка: " + ex.getMessage());
            }
        }));

        MenuItem miCalOff = new MenuItem("Отключить калибровку (cal off)");
        miCalOff.setOnAction(e -> runInBack(() -> sendTolerant("cal off")));

        Menu mFile = new Menu("Файл");
        mFile.getItems().addAll(miS1p, miS2p);
        Menu mDevice = new Menu("Прибор");
        mDevice.getItems().addAll(miInfo, miCalOff);

        MenuBar menu = new MenuBar(mFile, mDevice);

        BorderPane root = new BorderPane();
        root.setTop(new VBox(menu, top, lblMarker, lblLoad, lblSummary));
        root.setCenter(tabs);
        root.setBottom(logArea);

        refreshPorts();
        stage.setScene(new Scene(root, 1280, 900));
        stage.setOnCloseRequest(e -> {
            continuous = false;
            vna.close();
        });
        stage.show();
    }

    // ================= прибор =================

    private void refreshPorts() {
        cbPort.getItems().clear();
        for (SerialPort p : SerialPort.getCommPorts())
            cbPort.getItems().add(p.getSystemPortName() + " — " + p.getDescriptivePortName());
        if (!cbPort.getItems().isEmpty()) cbPort.getSelectionModel().selectFirst();
        log("Найдено COM-портов: " + cbPort.getItems().size());
    }

    private void toggleConnect() {
        if (vna.isOpen()) {
            continuous = false;
            vna.close();
            btnConnect.setText("Подключить");
            cbPort.setDisable(false);
            log("Отключено");
            return;
        }
        String item = cbPort.getValue();
        if (item == null) {
            log("Сначала выберите COM-порт");
            return;
        }
        try {
            vna.open(item.split(" — ")[0].trim());
            List<String> ver = vna.cmd("version");
            log("Подключено. Прошивка: " + String.join(" ", ver));
            btnConnect.setText("Отключить");
            cbPort.setDisable(true);
            applyBandwidthPower();
        } catch (Exception e) {
            log("Ошибка подключения: " + e.getMessage());
            vna.close();
        }
    }

    private void applyBandwidthPower() {
        String bw = cbBandwidth.getValue();
        if (bw != null) sendTolerant("bandwidth " + bw.charAt(0));
        String pw = cbPower.getValue();
        if (pw != null) sendTolerant("power " + pw);
    }

    /** Команда, которую прошивка может не знать, — не роняем приложение. */
    private void sendTolerant(String cmd) {
        try {
            List<String> r = vna.cmd(cmd);
            boolean err = r.stream().anyMatch(s -> {
                String l = s.toLowerCase(Locale.ROOT);
                return l.contains("error") || l.contains("unknown") || l.contains("syntax");
            });
            log(cmd + (err ? " — не поддерживается этой прошивкой" : " — принято"));
        } catch (Exception e) {
            log(cmd + " — ошибка: " + e.getMessage());
        }
    }

    // ================= измерения =================

    private void scanSingle() {
        if (!vna.isOpen()) {
            log("Сначала подключитесь к прибору");
            return;
        }
        if (scanning) {
            log("Идёт измерение, подождите");
            return;
        }
        scanning = true;
        Thread t = new Thread(() -> {
            try {
                SweepData d = scanOnce();
                Platform.runLater(() -> show(d));
            } catch (Exception e) {
                String msg = e.getMessage();
                Platform.runLater(() -> log("Ошибка измерения: " + msg));
            } finally {
                scanning = false;
            }
        }, "single-scan");
        t.setDaemon(true);
        t.start();
    }

    private void toggleContinuous() {
        if (continuous) {
            continuous = false;
            log("Непрерывное сканирование остановлено");
            return;
        }
        if (!vna.isOpen()) {
            log("Сначала подключитесь к прибору");
            btnCont.setSelected(false);
            return;
        }
        continuous = true;
        Thread t = new Thread(() -> {
            while (continuous && vna.isOpen()) {
                try {
                    SweepData d = scanOnce();
                    Platform.runLater(() -> show(d));
                } catch (Exception e) {
                    String msg = e.getMessage();
                    Platform.runLater(() -> {
                        log("Ошибка измерения: " + msg);
                        btnCont.setSelected(false);
                    });
                    break;
                }
            }
        }, "continuous-scan");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Один скан. Бинарный протокол — в разы быстрее. При сбое — откат на консоль.
     */
    private SweepData scanOnce() throws Exception {
        long start = toHz(tfStart.getText());
        long stop = toHz(tfStop.getText());
        int points = cbPoints.getValue();
        if (stop <= start)
            throw new IllegalArgumentException("Stop должен быть больше Start");

        if (cbBinary.isSelected()) {
            try {
                return binary.scan(start, stop, points);
            } catch (Exception e) {
                log("Бинарный протокол не сработал (" + e.getMessage() + ") — консольный режим");
                cbBinary.setSelected(false);
            }
        }

        List<String> scanLines = vna.cmd("scan " + start + " " + stop + " " + points);
        double[] s11 = parsePairs(scanLines, points, "S11");

        double[] s21 = null;
        try {
            s21 = parsePairs(vna.cmd("data 1"), points, "S21");
        } catch (Exception e) {
            log("S21 недоступен: " + e.getMessage());
        }
        return SweepData.build(start, stop, points, s11, s21);
    }

    private double[] parsePairs(List<String> lines, int points, String tag) throws java.io.IOException {
        double[] out = new double[2 * points];
        int idx = 0;
        for (String line : lines) {
            if (idx >= out.length) break;
            String[] parts = line.trim().split("[\\s,]+");
            if (parts.length < 2) continue;
            try {
                out[idx++] = Double.parseDouble(parts[0]);
                out[idx++] = Double.parseDouble(parts[1]);
            } catch (NumberFormatException ignore) { }
        }
        if (idx < out.length)
            throw new java.io.IOException(tag + ": получено точек " + (idx / 2) + " из " + points);
        return out;
    }

    private static long toHz(String s) {
        double mhz = Double.parseDouble(s.replace(',', '.').trim());
        return Math.round(mhz * 1e6);
    }

    // ================= маркер по клику =================

    private void installClick(LineChart<Number, Number> chart, NumberAxis axis) {
        chart.setOnMouseClicked(ev -> {
            if (last == null) return;
            double axisX = axis.sceneToLocal(ev.getSceneX(), ev.getSceneY()).getX();
            if (Double.isNaN(axisX)) return;
            Number fVal = axis.getValueForDisplay(axisX);
            if (fVal == null) return;
            Point p = nearest(last, fVal.doubleValue() * 1e6);
            if (p == null) return;
            markerFreq = p.freqHz;
            show(last);
        });
    }

    private static Point nearest(SweepData d, double hz) {
        Point best = null;
        double bd = Double.MAX_VALUE;
        for (Point p : d.list) {
            double dd = Math.abs(p.freqHz - hz);
            if (dd < bd) { bd = dd; best = p; }
        }
        return best;
    }

    // ================= вывод =================

    private void show(SweepData d) {
        last = d;
        swrSeries.getData().clear();
        s21Series.getData().clear();
        tdrSeries.getData().clear();

        double maxSwr = 1;
        for (Point p : d.list) {
            double fm = p.freqHz / 1e6;
            if (!Double.isNaN(p.swr())) {
                swrSeries.getData().add(new XYChart.Data<>(fm, p.swr()));
                if (p.swr() < 100) maxSwr = Math.max(maxSwr, p.swr());
            }
            if (!Double.isNaN(p.s21db()))
                s21Series.getData().add(new XYChart.Data<>(fm, p.s21db()));
        }

        swrX.setLowerBound(d.startHz / 1e6);
        swrX.setUpperBound(d.stopHz / 1e6);
        s21X.setLowerBound(d.startHz / 1e6);
        s21X.setUpperBound(d.stopHz / 1e6);

        double want = Math.min(50, Math.ceil(maxSwr + 1));
        if (want > swrYMax || want < swrYMax / 2) {
            swrYMax = Math.max(2, want);
            swrY.setUpperBound(swrYMax);
        }

        addMarker(swrSeries, markerSwr, d, Point::swr);
        addMarker(s21Series, markerS21, d, Point::s21db);

        smith.draw(d.list, markerFreq == null ? Double.NaN : markerFreq);
        updateTdr(d);

        // ---------- подписи ----------
        lblSummary.setText(rangeSummary(d));

        Point best = d.best();
        Point target = markerFreq != null ? nearest(d, markerFreq) : best;
        if (target != null) {
            lblMarker.setText(String.format(Locale.US,
                    "%s: %.3f МГц | КСВ %s | R %s Ом | X %s Ом | |Z| %s Ом | S21 %s дБ",
                    markerFreq != null ? "Маркер" : "Минимум КСВ",
                    target.freqHz / 1e6, fmt(target.swr()), fmt(target.r()), fmt(target.x()),
                    fmt(Math.hypot(target.r(), target.x())), fmt(target.s21db())));
            lblLoad.setText("Нагрузка: " + LoadRecognizer.describe(target));
        } else {
            lblMarker.setText("Нет достоверных данных S11");
            lblLoad.setText("");
        }
    }

    /**
     * Сводка S11/S21 по выбранному диапазону: минимум и максимум КСВ,
     * полоса КСВ ≤ 2 (самый широкий непрерывный участок), средний КСВ,
     * худшее затухание S21.
     */
    private String rangeSummary(SweepData d) {
        double minSwr = Double.NaN, maxSwr = Double.NaN, sum = 0;
        int cnt = 0;
        Point minP = null;
        Point worstS21 = null;

        for (Point p : d.list) {
            double s = p.swr();
            if (!Double.isNaN(s)) {
                cnt++;
                sum += s;
                if (Double.isNaN(maxSwr) || s > maxSwr) maxSwr = s;
                if (Double.isNaN(minSwr) || s < minSwr) { minSwr = s; minP = p; }
            }
            double db = p.s21db();
            if (!Double.isNaN(db) && (worstS21 == null || db < worstS21.s21db()))
                worstS21 = p;
        }
        if (cnt == 0) return "Сводка: нет достоверных данных S11 в диапазоне";

        // самый широкий непрерывный участок с КСВ <= 2
        double bandLo = Double.NaN, bandHi = Double.NaN;
        double curLo = Double.NaN, curHi = Double.NaN;
        for (Point p : d.list) {
            double s = p.swr();
            boolean ok = !Double.isNaN(s) && s <= 2;
            if (ok) {
                if (Double.isNaN(curLo)) curLo = p.freqHz;
                curHi = p.freqHz;
            } else if (!Double.isNaN(curLo)) {
                if (Double.isNaN(bandLo) || curHi - curLo > bandHi - bandLo) {
                    bandLo = curLo; bandHi = curHi;
                }
                curLo = Double.NaN;
            }
        }
        if (!Double.isNaN(curLo) && (Double.isNaN(bandLo) || curHi - curLo > bandHi - bandLo)) {
            bandLo = curLo; bandHi = curHi;
        }

        StringBuilder sb = new StringBuilder("Сводка по диапазону: ");
        sb.append(String.format(Locale.US,
                "мин. КСВ %.2f на %.3f МГц | макс. КСВ %.2f | средний КСВ %.2f",
                minSwr, minP.freqHz / 1e6, maxSwr, sum / cnt));
        if (!Double.isNaN(bandLo))
            sb.append(String.format(Locale.US, " | полоса КСВ≤2: %.3f–%.3f МГц (%.0f кГц)",
                    bandLo / 1e6, bandHi / 1e6, (bandHi - bandLo) / 1e3));
        else
            sb.append(" | полосы КСВ≤2 нет");
        if (worstS21 != null)
            sb.append(String.format(Locale.US, " | S21: %.1f дБ на %.3f МГц",
                    worstS21.s21db(), worstS21.freqHz / 1e6));
        return sb.toString();
    }

    private void addMarker(XYChart.Series<Number, Number> series, XYChart.Data<Number, Number> data,
                           SweepData d, ToDoubleFunction<Point> y) {
        if (markerFreq == null) return;
        Point p = nearest(d, markerFreq);
        if (p == null) return;
        double yv = y.applyAsDouble(p);
        if (Double.isNaN(yv)) return;
        data.setXValue(p.freqHz / 1e6);
        data.setYValue(yv);
        series.getData().add(data);
    }

    private static String fmt(double v) {
        return Double.isNaN(v) ? "—" : String.format(Locale.US, "%.2f", v);
    }

    // ================= TDR =================

    private void updateTdr(SweepData d) {
        // --- шаг 1: определяем VF ---
        double vf;
        String vfNote;
        Double len = parseLen();
        if (len != null) {
            // Сначала электрическая длина при VF = 1 (скорость света),
            // затем VF = физическая длина / электрическая длина.
            TdrEngine.Result r1 = TdrEngine.compute(d, 1.0);
            if (r1 == null) {
                lblTdr.setText("Мало точек для TDR");
                return;
            }
            double electrical = r1.distances[peakIndexBeyond(r1, 0.3)];
            if (electrical < 0.05) {
                lblTdr.setText("Пик отражения не найден — проверьте подключение кабеля");
                return;
            }
            vf = Math.max(0.01, Math.min(1.0, len / electrical));
            tfVf.setText(String.format(Locale.US, "%.3f", vf));
            vfNote = String.format(Locale.US,
                    "VF определён по длине %.2f м: электрическая длина %.2f м, VF = %.3f. ",
                    len, electrical, vf);
        } else {
            try {
                vf = Double.parseDouble(tfVf.getText().replace(',', '.').trim());
                if (vf <= 0 || vf > 1) throw new NumberFormatException();
            } catch (NumberFormatException e) {
                lblTdr.setText("VF: число от 0 до 1 (или укажите длину кабеля в метрах)");
                return;
            }
            vfNote = "";
        }

        // --- шаг 2: итоговый расчёт с найденным VF ---
        TdrEngine.Result r = TdrEngine.compute(d, vf);
        if (r == null) {
            lblTdr.setText("Мало точек для TDR");
            return;
        }
        for (int k = 0; k < r.distances.length; k += 4)
            tdrSeries.getData().add(new XYChart.Data<>(r.distances[k], r.magnitude[k]));

        double upper = Math.max(1, Math.min(r.distances[r.distances.length - 1], 200));
        tdrX.setLowerBound(0);
        tdrX.setUpperBound(upper);
        tdrX.setTickUnit(upper / 10);
        tdrY.setLowerBound(0);
        tdrY.setUpperBound(Math.max(0.1, r.magnitude[peakIndexBeyond(r, 0.3)] * 1.2));

        double peak = r.distances[peakIndexBeyond(r, 0.3)];
        lblTdr.setText(String.format(Locale.US,
                "%sTDR: главный пик отражения на %.2f м (VF %.2f, кабель «%s»). Пик на 0 м — отражение от входа.",
                vfNote, peak, r.velocityFactor, cbCable.getValue()));
    }

    /** Индекс максимума после расстояния minMeters — чтобы не «пикать» на входе кабеля. */
    private static int peakIndexBeyond(TdrEngine.Result r, double minMeters) {
        int idx = 0;
        double best = -1;
        for (int k = 0; k < r.distances.length; k++) {
            if (r.distances[k] < minMeters) continue;
            if (r.magnitude[k] > best) { best = r.magnitude[k]; idx = k; }
        }
        return idx;
    }

    /** Длина кабеля из поля; null — если не задана или некорректна. */
    private Double parseLen() {
        String s = tfLen.getText();
        if (s == null || s.isBlank()) return null;
        try {
            double v = Double.parseDouble(s.replace(',', '.').trim());
            return v > 0 && v <= 1000 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ================= TDR-профили =================

    private void saveProfile() {
        if (last == null) {
            log("Нет данных для сохранения профиля");
            return;
        }
        double vf = currentVf(0.66);
        FileChooser fc = new FileChooser();
        fc.setTitle("Сохранить TDR-профиль");
        fc.setInitialFileName("tdr_profile.txt");
        File f = fc.showSaveDialog(stage);
        if (f == null) return;
        try {
            TdrProfileStore.save(f, last, vf);
            log("Профиль сохранён: " + f.getAbsolutePath());
        } catch (Exception e) {
            log("Ошибка сохранения профиля: " + e.getMessage());
        }
    }

    private void loadProfile() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Загрузить TDR-профиль");
        File f = fc.showOpenDialog(stage);
        if (f == null) return;
        try {
            TdrProfileStore.Profile p = TdrProfileStore.load(f);
            tfStart.setText(String.format(Locale.US, "%.6f", p.startHz / 1e6));
            tfStop.setText(String.format(Locale.US, "%.6f", p.stopHz / 1e6));
            cbPoints.getSelectionModel().select(Integer.valueOf(p.points));
            tfVf.setText(String.valueOf(p.vf));
            SweepData d = SweepData.build(p.startHz, p.stopHz, p.points, p.s11, null);
            markerFreq = null;
            show(d);
            log("Профиль загружен: " + f.getAbsolutePath()
                    + String.format(Locale.US, " (диапазон %.3f–%.3f МГц, VF %.2f)",
                    p.startHz / 1e6, p.stopHz / 1e6, p.vf));
        } catch (Exception e) {
            log("Ошибка загрузки профиля: " + e.getMessage());
        }
    }

    private double currentVf(double fallback) {
        try {
            double vf = Double.parseDouble(tfVf.getText().replace(',', '.').trim());
            return (vf > 0 && vf <= 1) ? vf : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ================= сервисное =================

    private void runInBack(Runnable task) {
        if (!vna.isOpen()) {
            log("Сначала подключитесь к прибору");
            return;
        }
        Thread t = new Thread(() -> {
            try {
                task.run();
            } catch (Exception e) {
                Platform.runLater(() -> log("Ошибка: " + e.getMessage()));
            }
        });
        t.setDaemon(true);
        t.start();
    }

    // ================= сохранение Touchstone =================

    private void saveTouchstone(boolean twoPort) {
        if (last == null) {
            log("Нет данных для сохранения");
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Сохранить измерение");
        fc.setInitialFileName("sweep" + (twoPort ? ".s2p" : ".s1p"));
        File f = fc.showSaveDialog(stage);
        if (f == null) return;
        try (PrintWriter w = new PrintWriter(f, StandardCharsets.UTF_8)) {
            w.println("! LiteVNA64 JavaFX control panel");
            w.println("# HZ S RI R 50");
            for (Point p : last.list) {
                if (twoPort) {
                    w.printf(Locale.US, "%d %.8g %.8g %.8g %.8g 0 0 0 0%n",
                            (long) p.freqHz, p.s11re, p.s11im, p.s21re, p.s21im);
                } else {
                    w.printf(Locale.US, "%d %.8g %.8g%n", (long) p.freqHz, p.s11re, p.s11im);
                }
            }
            log("Сохранено: " + f.getAbsolutePath());
        } catch (Exception e) {
            log("Ошибка сохранения: " + e.getMessage());
        }
    }

    private void log(String s) {
        String line = LocalTime.now().withNano(0) + "  " + s + "\n";
        if (Platform.isFxApplicationThread()) {
            appendLog(line);
        } else {
            Platform.runLater(() -> appendLog(line));
        }
    }

    private void appendLog(String line) {
        logArea.appendText(line);
        if (logArea.getText().length() > 20000) logArea.setText("");
    }

    private Button button(String text, javafx.event.EventHandler<javafx.event.ActionEvent> h) {
        Button b = new Button(text);
        b.setOnAction(h);
        return b;
    }
}
