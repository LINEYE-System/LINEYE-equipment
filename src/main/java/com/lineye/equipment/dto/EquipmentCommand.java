package com.lineye.equipment.dto;

public record EquipmentCommand (
        String commandId,
        String command,
        String testSessionId,
        Integer targetCount
){
}
