package com.lineye.equipment.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineye.equipment.config.EquipmentConfig;
import com.lineye.equipment.config.SimulatorConfig;
import com.lineye.equipment.data.CommandAckStore;
import com.lineye.equipment.data.PendingRunStore;
import com.lineye.equipment.data.RunRepository;
import com.lineye.equipment.dto.CommandAckRequest;
import com.lineye.equipment.dto.EquipmentCommand;
import com.lineye.equipment.dto.TighteningRunRequest;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
class EquipmentFleetTest {
    private static final List<String> IDS = IntStream.rangeClosed(1, 8).mapToObj(i -> "M0" + i).toList();
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path temp;

    @Test
    void 여덟_대가_동시_생산하고_각자_현재_제품을_완료한_뒤_STOP한다() throws Exception {
        try (Backend backend = new Backend(); EquipmentFleet fleet = fleet(backend)) {
            fleet.start();
            await(() -> IDS.stream().allMatch(id -> backend.polls(id) > 0));
            Map<String, String> starts = commandAll(backend, "START");
            await(() -> IDS.stream().allMatch(id -> backend.runs(id).size() >= 1));

            // M01만 멈춰도 M02~M08의 생산과 폴링은 계속된다.
            String m01Stop = backend.command("M01", "STOP");
            await(() -> backend.acks.containsKey(m01Stop));
            int m01Count = backend.runs("M01").size();
            int m02Count = backend.runs("M02").size();
            await(() -> backend.runs("M02").size() >= m02Count + 2);
            assertEquals(m01Count, backend.runs("M01").size());
            assertEquals("STOPPED", backend.acks.get(m01Stop).reportedState());
            assertEquals("RUNNING", backend.acks.get(starts.get("M02")).reportedState());

            Map<String, String> stops = new HashMap<>();
            stops.put("M01", m01Stop);
            IDS.stream().filter(id -> !id.equals("M01")).forEach(id -> stops.put(id, backend.command(id, "STOP")));
            await(() -> stops.values().stream().allMatch(backend.acks::containsKey));
            await(() -> IDS.stream().allMatch(id -> pending(id).isEmpty()));

            for (String id : IDS) {
                List<TighteningRunRequest> results = backend.runs(id);
                assertFalse(results.isEmpty(), id);
                assertEquals(0, results.size() % 2, id);
                Map<String, List<TighteningRunRequest>> products = results.stream()
                        .collect(Collectors.groupingBy(TighteningRunRequest::productId));
                for (var pair : products.values()) {
                    assertEquals(Set.of("L", "R"), pair.stream().map(TighteningRunRequest::position).collect(Collectors.toSet()));
                }
                var ack = backend.acks.get(stops.get(id));
                assertEquals("APPLIED", ack.status());
                assertEquals("STOPPED", ack.reportedState());
                assertTrue(results.stream().allMatch(run -> !OffsetDateTime.parse(run.endedAt())
                        .isAfter(OffsetDateTime.parse(ack.reportedAt()))));
                long last = results.stream().mapToLong(TighteningRunRequest::sequence).max().orElseThrow();
                assertEquals(Long.toString(last), Files.readString(runtime().resolve(id + "-sequence.txt")));
                Map<String, CommandAckRequest> stored = new CommandAckStore(runtime().resolve(id + "-commands.json")).loadAll();
                assertEquals(Set.of(starts.get(id), stops.get(id)), stored.keySet());
            }
        }
    }

    @Test
    void M01_조회가_실패해도_다른_일곱_대는_생산하며_M01도_복구되면_시작한다() throws Exception {
        try (Backend backend = new Backend(); EquipmentFleet fleet = fleet(backend)) {
            backend.badPolls.add("M01");
            Map<String, String> starts = commandAll(backend, "START");
            fleet.start();
            await(() -> IDS.stream().filter(id -> !id.equals("M01")).allMatch(id -> !backend.runs(id).isEmpty()));
            assertFalse(backend.acks.containsKey(starts.get("M01")));
            assertTrue(backend.runs("M01").isEmpty());
            assertTrue(backend.polls("M01") > 0);

            backend.badPolls.remove("M01");
            await(() -> !backend.runs("M01").isEmpty());
            Map<String, String> stops = commandAll(backend, "STOP");
            await(() -> stops.values().stream().allMatch(backend.acks::containsKey));
            await(() -> IDS.stream().allMatch(id -> pending(id).isEmpty()));
            assertTrue(IDS.stream().allMatch(id -> !backend.runs(id).isEmpty()));
        }
    }

    @Test
    void 여덟_대_통신_장애_후_각자의_JSON을_원래_ID와_순번으로_재전송한다() throws Exception {
        try (Backend backend = new Backend(); EquipmentFleet fleet = fleet(backend)) {
            backend.rejectRuns.set(true);
            fleet.start();
            Map<String, String> starts = commandAll(backend, "START");
            await(() -> starts.values().stream().allMatch(backend.acks::containsKey));
            await(() -> IDS.stream().allMatch(id -> !pending(id).isEmpty()));
            backend.available.set(false);
            Map<String, Long> pollCounts = IDS.stream().collect(Collectors.toMap(id -> id, backend::polls));
            await(() -> IDS.stream().allMatch(id -> backend.polls(id) >= pollCounts.get(id) + 8));
            await(this::filesQuiet);

            Map<String, List<TighteningRunRequest>> saved = new HashMap<>();
            for (String id : IDS) {
                saved.put(id, pending(id));
                assertFalse(saved.get(id).isEmpty());
                assertTrue(saved.get(id).stream().allMatch(run -> run.machineId().equals(id)));
            }
            assertTrue(backend.received.isEmpty());

            Map<String, String> stops = commandAll(backend, "STOP");
            backend.rejectRuns.set(false);
            backend.available.set(true);
            await(() -> stops.values().stream().allMatch(backend.acks::containsKey));
            await(() -> IDS.stream().allMatch(id -> pending(id).isEmpty()));
            for (String id : IDS) {
                for (TighteningRunRequest original : saved.get(id)) {
                    assertEquals(original, backend.received.get(original.eventId()));
                }
                List<Long> ordered = backend.order.get(id).stream().toList();
                assertEquals(ordered.stream().sorted().toList(), ordered, id);
            }
            assertEquals(saved.values().stream().mapToInt(List::size).sum(), backend.received.size());
        }
    }

    private EquipmentFleet fleet(Backend backend) throws IOException {
        Path runs = temp.resolve("runs.json");
        Path pools = temp.resolve("pools.json");
        var records = new ArrayList<Map<String, Object>>();
        for (String position : List.of("L", "R")) {
            records.add(Map.of("source", Map.of("productId", "source-product"), "measurement", Map.of(
                    "position", position, "result", "OK", "finalTorqueNm", 1.406,
                    "finalAngleDeg", 110, "totalTimeSec", 0.18,
                    "steps", List.of(Map.of("stepNo", 1, "name", "Tightening", "result", "OK",
                            "torqueNm", 1.406, "angleDeg", 110, "timeSec", 0.08)))));
        }
        JSON.writeValue(runs.toFile(), records);
        JSON.writeValue(pools.toFile(), Map.of("NORMAL", List.of("source-product")));
        var config = new SimulatorConfig(backend.url(), runtime().toString(), IDS.stream()
                .map(id -> new EquipmentConfig(id, "key-" + id, 1000L)).toList());
        return new EquipmentFleet(config, new RunRepository(runs, pools), 50);
    }

    private Path runtime() { return temp.resolve("runtime"); }

    private List<TighteningRunRequest> pending(String id) {
        try { return new PendingRunStore(runtime().resolve("pending").resolve(id)).loadAll(); }
        catch (IOException error) { throw new AssertionError(error); }
    }

    private boolean filesQuiet() {
        try (var files = Files.walk(runtime())) {
            return files.filter(path -> path.toString().endsWith(".json")).allMatch(path -> {
                try { return System.currentTimeMillis() - Files.getLastModifiedTime(path).toMillis() >= 600; }
                catch (IOException error) { throw new AssertionError(error); }
            });
        } catch (IOException error) { throw new AssertionError(error); }
    }

    private static Map<String, String> commandAll(Backend backend, String command) {
        return IDS.stream().collect(Collectors.toMap(id -> id, id -> backend.command(id, command)));
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) fail("설비 동작 대기 시간 초과");
            Thread.sleep(20);
        }
    }

    private static final class Backend implements AutoCloseable {
        final HttpServer server;
        final ExecutorService threads = Executors.newFixedThreadPool(24);
        final AtomicBoolean available = new AtomicBoolean(true);
        final AtomicBoolean rejectRuns = new AtomicBoolean();
        final Set<String> badPolls = ConcurrentHashMap.newKeySet();
        final Map<String, AtomicLong> pollCounts = new ConcurrentHashMap<>();
        final Map<String, ConcurrentLinkedQueue<EquipmentCommand>> queues = new ConcurrentHashMap<>();
        final Map<String, String> owners = new ConcurrentHashMap<>();
        final Map<String, CommandAckRequest> acks = new ConcurrentHashMap<>();
        final Map<String, TighteningRunRequest> received = new ConcurrentHashMap<>();
        final Map<String, ConcurrentLinkedQueue<Long>> order = new ConcurrentHashMap<>();
        final AtomicLong ids = new AtomicLong();

        Backend() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            IDS.forEach(id -> {
                pollCounts.put(id, new AtomicLong());
                queues.put(id, new ConcurrentLinkedQueue<>());
                order.put(id, new ConcurrentLinkedQueue<>());
            });
            server.createContext("/api/v1/ingest/", this::handle);
            server.setExecutor(threads);
            server.start();
        }

        String url() { return "http://127.0.0.1:" + server.getAddress().getPort(); }
        long polls(String id) { return pollCounts.get(id).get(); }
        List<TighteningRunRequest> runs(String id) {
            return received.values().stream().filter(run -> run.machineId().equals(id)).toList();
        }
        String command(String machineId, String command) {
            String id = Long.toString(ids.incrementAndGet());
            owners.put(id, machineId);
            queues.get(machineId).add(new EquipmentCommand(id, command, null, null));
            return id;
        }

        private void handle(HttpExchange exchange) throws IOException {
            try {
                String path = exchange.getRequestURI().getPath();
                byte[] body = exchange.getRequestBody().readAllBytes();
                String key = exchange.getRequestHeaders().getFirst("X-API-Key");
                String machineId = key != null && key.startsWith("key-") ? key.substring(4) : "";
                if (!IDS.contains(machineId)) { reply(exchange, 401, Map.of()); return; }
                boolean polling = path.endsWith("/commands") && exchange.getRequestMethod().equals("GET");
                if (polling) pollCounts.get(machineId).incrementAndGet();
                if (!available.get() || (polling && badPolls.contains(machineId))) {
                    reply(exchange, 503, Map.of()); return;
                }
                if (polling) {
                    if (!exchange.getRequestURI().getQuery().equals("machineId=" + machineId)) {
                        reply(exchange, 403, Map.of()); return;
                    }
                    reply(exchange, 200, Map.of("pendingCommands", List.copyOf(queues.get(machineId))));
                } else if (path.endsWith("/runs")) {
                    if (rejectRuns.get()) { reply(exchange, 503, Map.of()); return; }
                    TighteningRunRequest run = JSON.readValue(body, TighteningRunRequest.class);
                    if (!run.machineId().equals(machineId)) { reply(exchange, 403, Map.of()); return; }
                    boolean fresh = received.putIfAbsent(run.eventId(), run) == null;
                    if (fresh) order.get(machineId).add(run.sequence());
                    reply(exchange, fresh ? 201 : 200, Map.of());
                } else if (path.endsWith("/ack")) {
                    String id = path.substring("/api/v1/ingest/commands/".length(), path.length() - "/ack".length());
                    if (!machineId.equals(owners.get(id))) { reply(exchange, 403, Map.of()); return; }
                    acks.putIfAbsent(id, JSON.readValue(body, CommandAckRequest.class));
                    queues.get(machineId).removeIf(command -> command.commandId().equals(id));
                    reply(exchange, 200, Map.of());
                } else reply(exchange, 404, Map.of());
            } finally { exchange.close(); }
        }

        private void reply(HttpExchange exchange, int status, Object data) throws IOException {
            byte[] body = JSON.writeValueAsString(data).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }

        @Override public void close() {
            server.stop(0);
            threads.shutdownNow();
        }
    }
}
