package com.lineye.equipment;

import com.lineye.equipment.client.EquipmentApiClient;
import com.lineye.equipment.data.CommandAckStore;
import com.lineye.equipment.data.RunRepository;
import com.lineye.equipment.dto.CommandAckRequest;
import com.lineye.equipment.dto.EquipmentCommand;
import com.lineye.equipment.simulator.VirtualEquipment;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class Main {

    public static void main(String[] args) throws Exception {

        if (args.length != 0 && args.length != 3) {
            throw new IllegalArgumentException(
                    "실행 인자: <machineId> <baseUrl> <apiKey>"
            );
        }

        String machineId = args.length == 0 ? "EQ-01" : args[0];
        String baseUrl = args.length == 0 ? "http://localhost:8081" : args[1];
        String apiKey = args.length == 0 ? "mock-key" : args[2];

        RunRepository repository = new RunRepository(
                Path.of("data/processed/runs.json"),
                Path.of("data/processed/pools.json")
        );

        EquipmentApiClient apiClient =
                new EquipmentApiClient(
                        baseUrl,
                        apiKey
                );

        VirtualEquipment equipment =
                new VirtualEquipment(machineId, repository, 0, apiClient);

        CommandAckStore commandAckStore = new CommandAckStore(
                Path.of("data/runtime", machineId + "-commands.json")
        );

        Map<String, CommandAckRequest> processedCommands = commandAckStore.loadAll();

        ExecutorService productionExecutor = Executors.newSingleThreadExecutor();
        Future<Void> productionFuture = null;

        ExecutorService sendExecutor = Executors.newSingleThreadExecutor();
        Future<Void> sendFuture = null;

        EquipmentCommand pendingStop = null;

        try{
            while (true) {

                //작업이 들어갔고, 종료되었다면
                if(productionFuture != null && productionFuture.isDone()) {
                    try {
                        productionFuture.get();
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();

                        if(cause instanceof IOException) {
                            System.out.println("[작업 오류] 체결 결과 처리 중 입출력 오류: " + cause);
                        } else {
                            throw e;
                        }
                    } finally {
                        productionFuture = null;
                    }
                }

                if (sendFuture != null && sendFuture.isDone()) {
                    try {
                        sendFuture.get();
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();

                        if (cause instanceof IOException) {
                            System.err.println("[결과 전송 오류] " + cause);
                        } else {
                            throw e;
                        }
                    } finally {
                        sendFuture = null;
                    }
                }

                if (sendFuture == null) {
                    sendFuture = sendExecutor.submit(() -> {
                        equipment.sendPendingRuns();
                        return null;
                    });
                }

                List<EquipmentCommand> commands;

                try{
                    commands = apiClient.getCommands(machineId);
                } catch (IOException e) {
                    System.out.println(
                            "[폴링 실패] " + e + " / 1초 후 다시 조회합니다."
                    );

                    Thread.sleep(1000);
                    continue;
                }


                System.out.println("[폴링] 명령 조회 완료");

                for (EquipmentCommand command : commands) {

                    CommandAckRequest ack =
                            processedCommands.get(command.commandId());

                    if (ack != null) {

                        trySendAck(apiClient, command.commandId(), ack);
                        continue;
                    }

                    if(pendingStop != null) {
                        continue;
                    }

                    if("STOP".equals(command.command()) && productionFuture != null) {
                        pendingStop = command;

                        System.out.println("[중단 요청] 현재 제품 완료 후 중단합니다.");

                        continue;
                    }

                    ack = equipment.executeCommand(command);
                    processedCommands.put(command.commandId(), ack);
                    commandAckStore.saveAll(processedCommands);
                    trySendAck(apiClient, command.commandId(), ack);
                }

                if(pendingStop != null && productionFuture == null) {
                    CommandAckRequest ack = equipment.executeCommand(pendingStop);

                    processedCommands.put(pendingStop.commandId(), ack);
                    commandAckStore.saveAll(processedCommands);

                    trySendAck(apiClient, pendingStop.commandId(), ack);

                    pendingStop = null;
                }

                if (equipment.isRunning() && pendingStop == null && productionFuture == null) {
                    productionFuture = productionExecutor.submit(() -> {
                        equipment.runProduct();
                        return null;
                    });
                }

                Thread.sleep(1000);
            }
        } finally {
            productionExecutor.shutdown();
            sendExecutor.shutdown();
        }


    }

    private static void trySendAck(
            EquipmentApiClient apiClient,
            String commandId,
            CommandAckRequest ack
    ) throws InterruptedException {
        try {
            apiClient.sendAck(commandId, ack);
        } catch (IOException e) {
            System.err.println(
                    "[ACK 전송 실패] 명령 ID: " + commandId + " / " + e
            );
        }
    }
}
