package com.lineye.equipment.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineye.equipment.dto.CommandAckRequest;
import com.lineye.equipment.dto.EquipmentCommand;
import com.lineye.equipment.dto.TighteningRunRequest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public class EquipmentApiClient {

    private final HttpClient client;
    private final ObjectMapper mapper;
    private final String baseUrl;
    private final String apiKey;

    public EquipmentApiClient(String baseUrl, String apiKey) {

        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.mapper = new ObjectMapper();

        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public void sendRun(TighteningRunRequest request)
            throws IOException, InterruptedException {

        HttpResponse<String> response = post("/api/v1/ingest/runs", request);

        if (response.statusCode() != 201
                && response.statusCode() != 200) {

            throw new IOException(
                    "체결 데이터 전송 실패: " + response.statusCode()
            );
        }

        System.out.println("[" + request.machineId() + "] 전송 성공: " + response.statusCode()
                + " / 순번: " + request.sequence());
    }

    public List<EquipmentCommand> getCommands(String machineId)
            throws IOException, InterruptedException {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        baseUrl + "/api/v1/ingest/commands?machineId="
                                + machineId
                ))
                .header("X-API-Key", apiKey)
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 200) {
            throw new IOException("명령 조회 실패: " + response.statusCode());
        }

        JsonNode root = mapper.readTree(response.body());

        List<EquipmentCommand> commands = new ArrayList<>();

        for (JsonNode node : root.get("pendingCommands")) {
            commands.add(
                    mapper.convertValue(node, EquipmentCommand.class)
            );
        }

        return commands;
    }

    public void sendAck(String commandId, CommandAckRequest request)
            throws IOException, InterruptedException {

        HttpResponse<String> response = post(
                "/api/v1/ingest/commands/" + commandId + "/ack",
                request
        );

        if (response.statusCode() != 200) {
            throw new IOException("ACK 전송 실패: " + response.statusCode());
        }

        System.out.println("ACK 전송 성공: " + commandId);
    }

    private HttpResponse<String> post(String path, Object request)
            throws IOException, InterruptedException {

        String json = mapper.writeValueAsString(request);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .header("X-API-Key", apiKey)
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        return client.send(
                httpRequest,
                HttpResponse.BodyHandlers.ofString()
        );
    }
}
