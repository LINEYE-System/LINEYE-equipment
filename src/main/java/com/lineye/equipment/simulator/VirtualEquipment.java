package com.lineye.equipment.simulator;

import com.fasterxml.jackson.databind.JsonNode;
import com.lineye.equipment.data.RunRepository;

import java.util.List;
import java.util.Random;

public class VirtualEquipment {

    private final String machineId;
    private final RunRepository repository;
    private String condition = "NORMAL";

    private final Random random = new Random();

    private final double faultProbability;

    private final List<String> faultConditions;

    private int normalProductsRemaining = 3;

    private long productSequence = 0;

    public VirtualEquipment(String machineId, RunRepository repository, double faultProbability) {

        if (faultProbability < 0 || faultProbability > 1) {
            throw new IllegalArgumentException(
                    "확률은 0~1 사이여야 합니다."
            );
        }

        this.machineId = machineId;
        this.repository = repository;
        this.faultProbability = faultProbability;
        this.faultConditions = repository.getFaultConditions();
    }

    public void runProduct()
            throws InterruptedException {

        checkFaultOccurrence();

        List<JsonNode> runs =
                repository.selectProduct(condition);

        String productId = machineId + "-P" + (++productSequence);

        System.out.println("제품 생산 시작: " + productId);
        System.out.println("현재 실험 조건: " + condition);

        // 왼쪽 먼저, 오른쪽 나중에 체결
        for (String position : List.of("L", "R")) {
            for (JsonNode run : runs) {
                if (position.equals(run.get("position").asText())) {
                    tighten(productId, run);
                }
            }
        }

        System.out.println("제품 생산 완료: " + productId);
    }

    private void tighten(String productId, JsonNode run)
            throws InterruptedException {

        String position = run.get("position").asText();

        System.out.println("체결 시작: " + position);

        long elapsedMs = 0;

        for (JsonNode step : run.get("steps")) {

            String name = step.get("name").asText();

            double timeSec = step.path("timeSec").asDouble(0);

            long durationMs = Math.round(timeSec * 1000);

            System.out.println("현재 단계: " + name);

            Thread.sleep(durationMs);

            elapsedMs += durationMs;
        }

        long totalMs = Math.round(
                run.get("totalTimeSec").asDouble() * 1000
        );

        Thread.sleep(Math.max(0, totalMs - elapsedMs));

        System.out.println("체결 완료: " + position);
        System.out.println("제품 ID: " + productId);
        System.out.println(run.toPrettyString());
    }

    public void simulateFault(String faultCondition) {

        if ("NORMAL".equals(faultCondition)
                || !repository.hasCondition(faultCondition)) {

            throw new IllegalArgumentException(
                    "잘못된 이상 조건: " + faultCondition
            );
        }

        this.condition = faultCondition;

        System.out.println(
                "[이상 발생] " + machineId + ": " + condition
        );
    }

    public void simulateRecovery() {

        this.condition = "NORMAL";

        this.normalProductsRemaining = 3;

        System.out.println("[정상 복구] " + machineId);
    }

    private void checkFaultOccurrence() {

        // 이미 이상 상태라면 현재 상태 유지
        if (!"NORMAL".equals(condition)) {
            return;
        }

        // 처음 3개 제품은 정상 생산
        if (normalProductsRemaining > 0) {
            normalProductsRemaining--;
            return;
        }

        // 이상 발생 확률 계산
        if (random.nextDouble() < faultProbability) {

            int index = random.nextInt(faultConditions.size());

            String fault = faultConditions.get(index);

            simulateFault(fault);
        }
    }
}