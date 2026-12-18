package com.lineye.equipment.dto;

public record CommandAckRequest(
        String status,
        String reportedState,
        String reportedAt,
        String reason
) {
}
