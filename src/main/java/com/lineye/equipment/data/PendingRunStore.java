package com.lineye.equipment.data;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineye.equipment.dto.TighteningRunRequest;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class PendingRunStore {

    private final Path directory;
    private final ObjectMapper mapper = new ObjectMapper();

    public PendingRunStore(Path directory) throws IOException {
        this.directory = directory;
        Files.createDirectories(directory);
    }

    public void save(TighteningRunRequest request) throws IOException {
        Path filePath =
                directory.resolve(request.eventId() + ".json");

        Path temporaryPath =
                directory.resolve(request.eventId() + ".tmp");

        mapper.writeValue(temporaryPath.toFile(), request);

        Files.move(
                temporaryPath,
                filePath,
                StandardCopyOption.ATOMIC_MOVE
        );
    }

    public void delete(String eventId) throws IOException {
        Path filePath = directory.resolve(eventId + ".json");
        Files.deleteIfExists(filePath);
    }

    public List<TighteningRunRequest> loadAll() throws IOException {
        List<TighteningRunRequest> requests = new ArrayList<>();

        try (DirectoryStream<Path> files =
                     Files.newDirectoryStream(directory, "*.json")) {

            for (Path file : files) {
                TighteningRunRequest request = mapper.readValue(
                        file.toFile(),
                        TighteningRunRequest.class
                );

                requests.add(request);
            }
        }

        requests.sort(
                Comparator.comparingLong(TighteningRunRequest::sequence)
        );

        return requests;
    }
}