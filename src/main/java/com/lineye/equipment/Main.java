package com.lineye.equipment;

import com.lineye.equipment.client.EquipmentApiClient;
import com.lineye.equipment.data.RunRepository;
import com.lineye.equipment.dto.CommandAckRequest;
import com.lineye.equipment.dto.EquipmentCommand;
import com.lineye.equipment.simulator.VirtualEquipment;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Main {

    public static void main(String[] args) throws Exception {

        RunRepository repository = new RunRepository(
                Path.of("data/processed/runs.json"),
                Path.of("data/processed/pools.json")
        );

        EquipmentApiClient apiClient =
                new EquipmentApiClient(
                        "http://localhost:8081",
                        "mock-key"
                );

        VirtualEquipment equipment =
                new VirtualEquipment("EQ-01", repository, 0, apiClient);

        Map<String, CommandAckRequest> processedCommands = new HashMap<>();

        while (true) {

            List<EquipmentCommand> commands =
                    apiClient.getCommands("EQ-01");

            for (EquipmentCommand command : commands) {

                CommandAckRequest ack =
                        processedCommands.get(command.commandId());

                if (ack == null) {

                    ack = equipment.executeCommand(command.command());

                    processedCommands.put(command.commandId(), ack);
                }

                apiClient.sendAck(command.commandId(), ack);
            }

            if (equipment.isRunning()) {
                equipment.runProduct();
            }

            Thread.sleep(1000);
        }
    }
}