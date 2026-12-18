package com.lineye.equipment.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class SequenceStore {

    private final Path filePath;
    private long sequence;

    public SequenceStore(Path filePath) throws IOException {

        this.filePath = filePath;

        Files.createDirectories(filePath.getParent());

        if (Files.exists(filePath)) {
            sequence = Long.parseLong(
                    Files.readString(filePath).trim()
            );
        } else {
            sequence = 0;
        }
    }

    public synchronized long next() throws IOException {

        long nextSequence = sequence + 1;

        Files.writeString(
                filePath,
                String.valueOf(nextSequence)
        );

        sequence = nextSequence;

        return sequence;
    }
}