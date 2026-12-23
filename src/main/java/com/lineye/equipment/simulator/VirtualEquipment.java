package com.lineye.equipment.simulator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineye.equipment.client.EquipmentApiClient;
import com.lineye.equipment.data.PendingRunStore;
import com.lineye.equipment.data.RunRepository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import com.lineye.equipment.data.SequenceStore;
import com.lineye.equipment.dto.CommandAckRequest;
import com.lineye.equipment.dto.EquipmentCommand;
import com.lineye.equipment.dto.StepRequest;
import com.lineye.equipment.dto.TighteningRunRequest;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.UUID;

public class VirtualEquipment {

    private final String machineId;
    private final RunRepository repository;
    private String condition = "NORMAL";

    private final Random random = new Random();

    private final double faultProbability;

    private final List<String> faultConditions;

    private int normalProductsRemaining = 3;

    private final ObjectMapper mapper = new ObjectMapper();

    private final SequenceStore sequenceStore;
    private final PendingRunStore pendingRunStore;

    private final EquipmentApiClient apiClient;

    private String state = "STOPPED";

    private String testSessionId;
    private int remainingTestRuns;

    public VirtualEquipment(String machineId, RunRepository repository, double faultProbability, EquipmentApiClient apiClient) throws IOException{
        this(machineId, repository, faultProbability, apiClient, Path.of("data/runtime"), 0);
    }

    public VirtualEquipment(String machineId, RunRepository repository, double faultProbability,
                            EquipmentApiClient apiClient, Path runtimeRoot, long initialSequence) throws IOException {

        if (faultProbability < 0 || faultProbability > 1) {
            throw new IllegalArgumentException(
                    "확률은 0~1 사이여야 합니다."
            );
        }

        this.machineId = machineId;
        this.repository = repository;
        this.faultProbability = faultProbability;
        this.faultConditions = repository.getFaultConditions();
        this.sequenceStore = new SequenceStore(
                runtimeRoot.resolve(machineId + "-sequence.txt"), initialSequence
        );
        this.pendingRunStore = new PendingRunStore(
                runtimeRoot.resolve("pending").resolve(machineId)
        );
        this.apiClient = apiClient;
    }

    public void runProduct()
            throws IOException, InterruptedException {

        checkFaultOccurrence();

        List<JsonNode> runs =
                repository.selectProduct(condition);

        String productId = "P-" + UUID.randomUUID();

        log("제품 생산 시작: " + productId + " / 조건: " + condition);

        // 왼쪽 먼저, 오른쪽 나중에 체결
        for (String position : List.of("L", "R")) {
            for (JsonNode run : runs) {
                if (position.equals(run.get("position").asText())) {
                    tighten(productId, run);
                }
            }
        }

        log("제품 생산 완료: " + productId);

        if (isTesting()) {
            remainingTestRuns -= 2;

            if (remainingTestRuns == 0) {
                state = "STOPPED";
                testSessionId = null;

                log("시험 생산 완료");
            }
        }
    }

    public void sendPendingRuns() throws IOException, InterruptedException {
        List<TighteningRunRequest> pendingRuns =
                pendingRunStore.loadAll();

        for (TighteningRunRequest request : pendingRuns) {
            log(
                    "[저장 결과 전송] 순번: " + request.sequence()
                            + " / eventId: " + request.eventId()
            );

            apiClient.sendRun(request);

            pendingRunStore.delete(request.eventId());
        }
    }

    private void tighten(String productId, JsonNode run)
            throws IOException, InterruptedException {

        String startedAt = OffsetDateTime.now().toString();
        String position = run.get("position").asText();

        log("체결 시작: " + position);

        long elapsedMs = 0;

        for (JsonNode step : run.get("steps")) {

            String name = step.get("name").asText();

            double timeSec = step.path("timeSec").asDouble(0);

            long durationMs = Math.round(timeSec * 1000);

            log("현재 단계: " + name);

            Thread.sleep(durationMs);

            elapsedMs += durationMs;
        }

        long totalMs = Math.round(
                run.get("totalTimeSec").asDouble() * 1000
        );

        Thread.sleep(Math.max(0, totalMs - elapsedMs));

        String endedAt = OffsetDateTime.now().toString();

        TighteningRunRequest request = createRequest(
                productId,
                run,
                startedAt,
                endedAt
        );

        pendingRunStore.save(request);
        log("체결 완료·로컬 저장: " + position + " / 순번: " + request.sequence() + " / 제품: " + productId);
    }

    public void simulateRecovery() {

        this.condition = "NORMAL";

        this.normalProductsRemaining = 3;

        log("정상 복구");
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

    public void simulateFault(String faultCondition) {

        if ("NORMAL".equals(faultCondition)
                || !repository.hasCondition(faultCondition)) {

            throw new IllegalArgumentException(
                    "잘못된 이상 조건: " + faultCondition
            );
        }

        this.condition = faultCondition;

        log(
                "[이상 발생] " + machineId + ": " + condition
        );
    }

    private void log(String message) {
        System.out.println("[" + machineId + "] " + message);
    }

    private TighteningRunRequest createRequest(
            String productId,
            JsonNode run,
            String startedAt,
            String endedAt
    ) throws IOException{

        List<StepRequest> steps = new ArrayList<>();

        for (JsonNode step : run.get("steps")) {

            StepRequest stepRequest =
                    mapper.convertValue(step, StepRequest.class);

            steps.add(stepRequest);
        }

        return new TighteningRunRequest(
                UUID.randomUUID().toString(),
                machineId,
                productId,
                sequenceStore.next(),
                run.get("position").asText(),
                isTesting() ? "TEST" : "PRODUCTION",
                testSessionId,
                startedAt,
                endedAt,
                run.get("result").asText(),
                nullableDouble(run.get("finalTorqueNm")),
                nullableDouble(run.get("finalAngleDeg")),
                nullableDouble(run.get("totalTimeSec")),
                steps
        );
    }

    private Double nullableDouble(JsonNode node) {

        if (node == null || node.isNull()) {
            return null;
        }

        return node.asDouble();
    }

    public boolean isRunning() {
        return "RUNNING".equals(state) || "TEST_RUNNING".equals(state);
    }

    public boolean isTesting() {
        return "TEST_RUNNING".equals(state);
    }

    public CommandAckRequest executeCommand(EquipmentCommand command) {

        String status = "APPLIED";
        String reason = null;

        switch (command.command()) {

            case "START" -> {
                if ("STOPPED".equals(state)) {
                    state = "RUNNING";
                } else {
                    status = "FAILED";
                    reason = "이미 가동 중인 설비입니다.";
                }
            }

            case "TEST" -> {
                int targetCount = command.targetCount() == null
                        ? 10 : command.targetCount();

                if (!"STOPPED".equals(state)) {
                    status = "FAILED";
                    reason = "정지된 설비만 시험 가동할 수 있습니다.";
                } else if (command.testSessionId() == null
                        || command.testSessionId().isBlank()) {
                    status = "FAILED";
                    reason = "시험 세션 ID가 필요합니다.";
                } else if (targetCount <= 0 || targetCount % 2 != 0) {
                    status = "FAILED";
                    reason = "시험 체결 수량은 양의 짝수여야 합니다.";
                } else {
                    state = "TEST_RUNNING";
                    testSessionId = command.testSessionId();
                    remainingTestRuns = targetCount;
                }
            }

            case "STOP" -> {
                if (isRunning()) {
                    state = "STOPPED";
                    testSessionId = null;
                    remainingTestRuns = 0;
                } else {
                    status = "FAILED";
                    reason = "이미 중단된 설비입니다.";
                }
            }

            default -> {
                status = "FAILED";
                reason = "지원하지 않는 명령입니다.";
            }
        }

        return new CommandAckRequest(
                status,
                state,
                OffsetDateTime.now().toString(),
                reason
        );
    }
}
