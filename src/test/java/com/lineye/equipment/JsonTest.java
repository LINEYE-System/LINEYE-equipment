package com.lineye.equipment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonTest {

    @Test
    void 체결데이터_JSON_읽기() throws Exception {
        ObjectMapper mapper = new ObjectMapper();

        String json = """
                {
                    "finalTorque": 1.4,
                    "finalAngle": 110,
                    "totalTime": 1.8
                }
                """;

        var data = mapper.readTree(json);

        assertEquals(1.4, data.get("finalTorque").asDouble());
        assertEquals(110, data.get("finalAngle").asInt());
        assertEquals(1.8, data.get("totalTime").asDouble());
    }
}