package com.lineye.equipment.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

public class RunRepository {

    private final Map<String, List<JsonNode>> products = new HashMap<>();
    private final JsonNode pools;
    private final Random random = new Random();

    public RunRepository(Path runsPath, Path poolsPath) throws IOException {

        ObjectMapper mapper = new ObjectMapper();

        JsonNode runs = mapper.readTree(runsPath.toFile());
        pools = mapper.readTree(poolsPath.toFile());

        for (JsonNode run : runs) {

            String productId = run.get("source")
                    .get("productId").asText();

            JsonNode measurement = run.get("measurement");

            products.computeIfAbsent(
                    productId, key -> new ArrayList<>()
            ).add(measurement);
        }
    }

    public List<JsonNode> selectProduct(String condition) {

        JsonNode pool = pools.get(condition);

        if (pool == null || pool.isEmpty()) {
            throw new IllegalArgumentException(
                    "존재하지 않는 조건: " + condition
            );
        }

        int index = random.nextInt(pool.size());

        String productId = pool.get(index).asText();

        return List.copyOf(products.get(productId));
    }

    public int getProductCount() {
        return products.size();
    }

    public boolean hasCondition(String condition) {
        JsonNode pool = pools.get(condition);

        return pool != null && !pool.isEmpty();
    }

    public List<String> getFaultConditions() {

        List<String> conditions = new ArrayList<>();

        Iterator<String> iterator = pools.fieldNames();

        while (iterator.hasNext()) {

            String name = iterator.next();

            if (!"NORMAL".equals(name)) {
                conditions.add(name);
            }
        }

        return conditions;
    }


}