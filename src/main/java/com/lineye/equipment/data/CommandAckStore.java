package com.lineye.equipment.data;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineye.equipment.dto.CommandAckRequest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

public class CommandAckStore {

    private final Path filePath;
    private final ObjectMapper mapper = new ObjectMapper();

    public CommandAckStore(Path filePath) throws IOException {
        this.filePath = filePath;
        Files.createDirectories(filePath.getParent());
    }

    public Map<String, CommandAckRequest> loadAll() throws IOException {
        if (!Files.exists(filePath)) {
            return new HashMap<>();
        }

        return mapper.readValue(
                filePath.toFile(),
                new TypeReference<Map<String, CommandAckRequest>>() {}
        );
    }

    public void saveAll(Map<String, CommandAckRequest> commands)
            throws IOException {

        Path temporaryPath = filePath.resolveSibling(
                filePath.getFileName() + ".tmp"
        );

        mapper.writeValue(temporaryPath.toFile(), commands);

        Files.move(
                temporaryPath,
                filePath,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
        );
    }
}
