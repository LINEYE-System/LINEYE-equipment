package com.lineye.equipment.runtime;

import com.lineye.equipment.client.EquipmentApiClient;
import com.lineye.equipment.config.EquipmentConfig;
import com.lineye.equipment.data.CommandAckStore;
import com.lineye.equipment.data.RunRepository;
import com.lineye.equipment.dto.CommandAckRequest;
import com.lineye.equipment.dto.EquipmentCommand;
import com.lineye.equipment.simulator.VirtualEquipment;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

// 설비 한 대의 제어 루프와 생산·전송 작업, 명령 캐시를 소유한다.
public final class EquipmentRunner implements Runnable {
    private final String machineId;
    private final EquipmentApiClient apiClient;
    private final VirtualEquipment equipment;
    private final CommandAckStore ackStore;
    private final Map<String, CommandAckRequest> processedCommands;
    private final ExecutorService productionExecutor;
    private final ExecutorService sendExecutor;
    private final long pollIntervalMillis;
    private volatile boolean stopping;
    private volatile Thread pollingThread;

    public EquipmentRunner(EquipmentConfig config, String baseUrl, Path runtimeRoot, RunRepository repository)
            throws IOException {
        this(config, baseUrl, runtimeRoot, repository, 1000);
    }

    EquipmentRunner(EquipmentConfig config, String baseUrl, Path runtimeRoot, RunRepository repository,
                    long pollIntervalMillis) throws IOException {
        this.machineId = config.machineId();
        this.pollIntervalMillis = pollIntervalMillis;
        apiClient = new EquipmentApiClient(baseUrl, config.apiKey());
        equipment = new VirtualEquipment(machineId, repository, 0, apiClient, runtimeRoot,
                config.initialSequence() == null ? 0 : config.initialSequence());
        ackStore = new CommandAckStore(runtimeRoot.resolve(machineId + "-commands.json"));
        processedCommands = ackStore.loadAll();
        productionExecutor = Executors.newSingleThreadExecutor(task -> new Thread(task, machineId + "-production"));
        sendExecutor = Executors.newSingleThreadExecutor(task -> new Thread(task, machineId + "-send"));
    }

    @Override
    public void run() {
        pollingThread = Thread.currentThread();
        // 이 지역 변수들은 해당 Runner의 제어 스레드만 사용한다.
        Future<Void> productionFuture = null;
        Future<Void> sendFuture = null;
        EquipmentCommand pendingStop = null;
        boolean connected = false;
        log("실행 시작");
        try {
            while (!stopping) {
                // 끝난 작업에만 get()을 호출해야 체결 완료를 기다리며 조회가 막히지 않는다.
                if (productionFuture != null && productionFuture.isDone()) {
                    try {
                        completed(productionFuture, "체결 결과 처리");
                    } finally {
                        productionFuture = null;
                    }
                }
                if (sendFuture != null && sendFuture.isDone()) {
                    try {
                        completed(sendFuture, "결과 전송");
                    } finally {
                        sendFuture = null;
                    }
                }
                if (sendFuture == null) {
                    sendFuture = sendExecutor.submit(() -> { equipment.sendPendingRuns(); return null; });
                }

                List<EquipmentCommand> commands;
                try {
                    commands = apiClient.getCommands(machineId);
                } catch (IOException error) {
                    connected = false;
                    log("폴링 실패: " + error + " / 다음 주기에 재조회합니다.");
                    Thread.sleep(pollIntervalMillis);
                    continue;
                }
                if (!connected) {
                    log("명령 조회 연결 완료");
                    connected = true;
                }

                for (EquipmentCommand command : commands) {
                    CommandAckRequest ack = processedCommands.get(command.commandId());
                    if (ack != null) {
                        trySendAck(command.commandId(), ack);
                        continue;
                    }
                    if (pendingStop != null) continue;
                    if ("STOP".equals(command.command()) && productionFuture != null) {
                        // 현재 제품은 끝내되, 아래에서 다음 제품을 제출하지 못하게 한다.
                        pendingStop = command;
                        log("중단 요청: 현재 제품 완료 후 중단합니다.");
                        continue;
                    }
                    applyAndAcknowledge(command);
                }
                if (pendingStop != null && productionFuture == null) {
                    applyAndAcknowledge(pendingStop);
                    pendingStop = null;
                }
                if (equipment.isRunning() && pendingStop == null && productionFuture == null) {
                    // 직접 호출하지 않고 생산 스레드에 맡긴다. 제어 루프는 조회를 계속한다.
                    productionFuture = productionExecutor.submit(() -> { equipment.runProduct(); return null; });
                }
                Thread.sleep(pollIntervalMillis);
            }
        } catch (InterruptedException interrupted) {
            // 프로세스 종료 요청. STOP 명령의 제품 단위 정지와는 별개다.
        } catch (Exception error) {
            log("설비 실행 오류: " + error);
        } finally {
            productionExecutor.shutdown();
            sendExecutor.shutdown();
            finishExecutor(productionExecutor);
            finishExecutor(sendExecutor);
            log("실행 종료");
        }
    }

    private void completed(Future<Void> future, String operation) throws InterruptedException, ExecutionException {
        try {
            future.get();
        } catch (ExecutionException error) {
            if (error.getCause() instanceof IOException) log(operation + " 오류: " + error.getCause());
            else throw error;
        }
    }

    private void applyAndAcknowledge(EquipmentCommand command) throws IOException, InterruptedException {
        CommandAckRequest ack = equipment.executeCommand(command);
        processedCommands.put(command.commandId(), ack);
        ackStore.saveAll(processedCommands);
        trySendAck(command.commandId(), ack);
    }

    private void trySendAck(String commandId, CommandAckRequest ack) throws InterruptedException {
        try {
            apiClient.sendAck(commandId, ack);
            log("명령 " + commandId + ": " + ack.status() + " / " + ack.reportedState());
        } catch (IOException error) {
            log("ACK 전송 실패: " + commandId + " / " + error);
        }
    }

    void requestStop() {
        stopping = true;
        Thread thread = pollingThread;
        if (thread != null) thread.interrupt();
        else {
            productionExecutor.shutdown();
            sendExecutor.shutdown();
        }
    }

    private void finishExecutor(ExecutorService executor) {
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException interrupted) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void log(String message) {
        System.out.println("[" + machineId + "] " + message);
    }
}
