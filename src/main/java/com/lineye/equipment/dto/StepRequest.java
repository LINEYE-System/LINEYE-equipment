package com.lineye.equipment.dto;

public record StepRequest(
        int stepNo,
        String name,
        String result,
        Double torqueNm,
        Double angleDeg,
        Double timeSec
) {
}
