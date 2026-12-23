package com.lineye.equipment.config;

import com.lineye.equipment.data.SequenceStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SimulatorConfigTest {
    @TempDir Path temp;

    @Test
    void JSON에_지정한_여덟_설비를_읽고_키를_문자열_로그에_노출하지_않는다() throws Exception {
        Path config = temp.resolve("equipment.json");
        String machines = String.join(",", java.util.stream.IntStream.rangeClosed(1, 8).mapToObj(i ->
                "{\"machineId\":\"M0" + i + "\",\"apiKey\":\"secret-" + i + "\",\"initialSequence\":900001}").toList());
        Files.writeString(config, "{\"baseUrl\":\"http://localhost:8080/\",\"machines\":[" + machines + "]}");
        SimulatorConfig settings = SimulatorConfig.load(config);
        assertEquals(8, settings.machines().size());
        assertEquals("http://localhost:8080", settings.baseUrl());
        assertEquals("data/runtime", settings.runtimeDirectory());
        assertFalse(settings.toString().contains("secret-"));
    }

    @Test
    void 중복_ID_잘못된_ID_빈키_음수순번을_실행전에_거절한다() {
        EquipmentConfig m01 = new EquipmentConfig("M01", "key", 0L);
        assertThrows(IllegalArgumentException.class, () -> new SimulatorConfig("http://localhost:8080", null, List.of(m01, m01)));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentConfig("../M01", "key", null));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentConfig("M01", " ", null));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentConfig("M01", "key", -1L));
        assertThrows(IllegalArgumentException.class, () -> new SimulatorConfig("file:///tmp", null, List.of(m01)));
    }

    @Test
    void 초기순번은_새파일에만_적용하고_재실행하면_기존_순번을_유지한다() throws Exception {
        Path file = temp.resolve("M01-sequence.txt");
        SequenceStore first = new SequenceStore(file, 900131);
        assertEquals(900132, first.next());
        SequenceStore restarted = new SequenceStore(file, 0);
        assertEquals(900133, restarted.next());
        assertEquals("900133", Files.readString(file));
    }
}
