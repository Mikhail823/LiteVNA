module ru.litevna.litevna {
    requires javafx.controls;
    requires javafx.fxml;

    requires org.controlsfx.controls;
    requires org.kordamp.bootstrapfx.core;
    requires com.fazecast.jSerialComm;

    opens ru.litevna.litevna to javafx.fxml;
    exports ru.litevna.litevna;
}