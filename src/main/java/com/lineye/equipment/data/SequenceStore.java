package com.lineye.equipment.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class SequenceStore {

    private final Path filePath;
    private long sequence;

    public SequenceStore(Path filePath) throws IOException {
        this(filePath, 0);
    }

    public SequenceStore(Path filePath, long initialSequence) throws IOException {

        if (initialSequence < 0) throw new IllegalArgumentException("초기 순번은 0 이상이어야 합니다.");

        this.filePath = filePath;

        Files.createDirectories(filePath.getParent());

        if (Files.exists(filePath)) {
            sequence = Long.parseLong(
                    Files.readString(filePath).trim()
            );
        } else {
            sequence = initialSequence;
            Files.writeString(filePath, String.valueOf(sequence));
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
