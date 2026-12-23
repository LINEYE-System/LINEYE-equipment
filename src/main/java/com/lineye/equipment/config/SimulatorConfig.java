package com.lineye.equipment.config;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;

public record SimulatorConfig(String baseUrl, String runtimeDirectory, List<EquipmentConfig> machines) {
    public SimulatorConfig {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("백엔드 baseUrl이 필요합니다.");
        }
        URI uri = URI.create(baseUrl);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))) {
            throw new IllegalArgumentException("baseUrl은 http://localhost:8080 형태여야 합니다.");
        }
        baseUrl = baseUrl.replaceAll("/+$", "");
        runtimeDirectory = runtimeDirectory == null || runtimeDirectory.isBlank() ? "data/runtime" : runtimeDirectory;
        if (machines == null || machines.isEmpty()) {
            throw new IllegalArgumentException("실행할 설비를 한 대 이상 지정하세요.");
        }
        var ids = new HashSet<String>();
        for (EquipmentConfig machine : machines) {
            if (machine == null || !ids.add(machine.machineId())) {
                throw new IllegalArgumentException("같은 설정 파일에 설비 ID를 중복 지정할 수 없습니다.");
            }
        }
        machines = List.copyOf(machines);
    }

    public static SimulatorConfig load(Path file) throws IOException {
        return new ObjectMapper().readValue(file.toFile(), SimulatorConfig.class);
    }

    public Path runtimePath() {
        return Path.of(runtimeDirectory);
    }
}
