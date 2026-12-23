package com.lineye.equipment.config;

public record EquipmentConfig(String machineId, String apiKey, Long initialSequence) {
    public EquipmentConfig {
        if (machineId == null || !machineId.matches("[A-Za-z0-9_-]{1,20}")) {
            throw new IllegalArgumentException("설비 ID는 영문·숫자·밑줄·하이픈 1~20자여야 합니다.");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException(machineId + ": API Key가 필요합니다.");
        }
        if (initialSequence != null && initialSequence < 0) {
            throw new IllegalArgumentException(machineId + ": 초기 순번은 0 이상이어야 합니다.");
        }
    }

    @Override
    public String toString() {
        return "EquipmentConfig[machineId=" + machineId + ", apiKey=<redacted>, initialSequence=" + initialSequence + "]";
    }
}
