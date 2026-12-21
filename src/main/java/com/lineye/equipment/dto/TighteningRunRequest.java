package com.lineye.equipment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record TighteningRunRequest(
        String eventId,
        String machineId,
        String productId,
        long sequence,
        String position,
        String mode,
        @JsonInclude(JsonInclude.Include.NON_NULL) String testSessionId,
        String startedAt,
        String endedAt,
        String result,
        Double finalTorqueNm,
        Double finalAngleDeg,
        Double totalTimeSec,
        List<StepRequest> steps
) {
}
