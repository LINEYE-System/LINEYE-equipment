package com.lineye.equipment;

import com.lineye.equipment.config.EquipmentConfig;
import com.lineye.equipment.config.SimulatorConfig;
import com.lineye.equipment.data.RunRepository;
import com.lineye.equipment.runtime.EquipmentFleet;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class Main {
    public static void main(String[] args) throws Exception {
        SimulatorConfig config;
        if (args.length == 1) {
            config = SimulatorConfig.load(Path.of(args[0]));
        } else if (args.length == 0 || args.length == 3) {
            String machineId = args.length == 0 ? "EQ-01" : args[0];
            String baseUrl = args.length == 0 ? "http://localhost:8081" : args[1];
            String apiKey = args.length == 0 ? "mock-key" : args[2];
            config = new SimulatorConfig(baseUrl, "data/runtime",
                    List.of(new EquipmentConfig(machineId, apiKey, null)));
        } else {
            throw new IllegalArgumentException(
                    "실행 인자: <설정 JSON 경로> 또는 <machineId> <baseUrl> <apiKey>");
        }

        // 전처리한 측정 데이터는 한 번 읽고, 모든 설비가 읽기 용도로 함께 사용한다.
        RunRepository repository = new RunRepository(
                Path.of("data/processed/runs.json"), Path.of("data/processed/pools.json"));
        EquipmentFleet fleet = new EquipmentFleet(config, repository);
        Thread shutdownHook = new Thread(fleet::close, "equipment-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        try {
            System.out.println("실행 설비: " + config.machines().stream().map(EquipmentConfig::machineId).toList());
            fleet.start();
            while (!fleet.awaitTermination(1, TimeUnit.DAYS)) {
                // 각 설비의 제어 루프가 종료될 때까지 대기한다.
            }
        } finally {
            fleet.close();
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
                // JVM 종료 중이면 이미 등록된 종료 훅이 정리를 마친다.
            }
        }
    }
}
