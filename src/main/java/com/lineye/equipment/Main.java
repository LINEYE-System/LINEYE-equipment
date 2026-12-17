package com.lineye.equipment;

import com.lineye.equipment.data.RunRepository;
import com.lineye.equipment.simulator.VirtualEquipment;

import java.nio.file.Path;

public class Main {

    public static void main(String[] args) throws Exception {

        RunRepository repository = new RunRepository(
                Path.of("data/processed/runs.json"),
                Path.of("data/processed/pools.json")
        );

        VirtualEquipment equipment =
                new VirtualEquipment("EQ-01", repository, 1);

// 정상 제품 2개 생산
        for (int i = 0; i < 15; i++) {
            equipment.runProduct();
            Thread.sleep(1000);
        }

// 나사산 변형 발생
        equipment.simulateFault("101_deformed-thread");

// 이상 조건 제품 3개 생산
        for (int i = 0; i < 3; i++) {
            equipment.runProduct();
            Thread.sleep(1000);
        }

// 정상 상태 복구
        equipment.simulateRecovery();

// 정상 제품 2개 생산
        for (int i = 0; i < 2; i++) {
            equipment.runProduct();
            Thread.sleep(1000);
        }
    }
}