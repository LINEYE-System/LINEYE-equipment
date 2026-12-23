package com.lineye.equipment.runtime;

import com.lineye.equipment.config.EquipmentConfig;
import com.lineye.equipment.config.SimulatorConfig;
import com.lineye.equipment.data.RunRepository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class EquipmentFleet implements AutoCloseable {
    private final List<EquipmentRunner> runners = new ArrayList<>();
    private final ExecutorService controls;
    private final AtomicBoolean closed = new AtomicBoolean();
    private boolean started;

    public EquipmentFleet(SimulatorConfig config, RunRepository repository) throws IOException {
        this(config, repository, 1000);
    }

    EquipmentFleet(SimulatorConfig config, RunRepository repository, long pollIntervalMillis) throws IOException {
        AtomicInteger threadNumber = new AtomicInteger();
        // 각 제어 루프가 계속 실행되므로 설비 수만큼 스레드가 필요하다.
        controls = Executors.newFixedThreadPool(config.machines().size(),
                task -> new Thread(task, "equipment-poll-" + threadNumber.incrementAndGet()));
        try {
            for (EquipmentConfig machine : config.machines()) {
                runners.add(new EquipmentRunner(machine, config.baseUrl(), config.runtimePath(), repository, pollIntervalMillis));
            }
        } catch (IOException | RuntimeException error) {
            close();
            throw error;
        }
    }

    public synchronized void start() {
        if (started || closed.get()) throw new IllegalStateException("이미 시작했거나 종료한 설비 묶음입니다.");
        started = true;
        runners.forEach(controls::submit);
        // 이미 제출한 제어 루프는 계속 실행된다. 새 작업 제출만 막는다.
        controls.shutdown();
    }

    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return controls.awaitTermination(timeout, unit);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        runners.forEach(EquipmentRunner::requestStop);
        controls.shutdown();
        try {
            if (!controls.awaitTermination(25, TimeUnit.SECONDS)) controls.shutdownNow();
        } catch (InterruptedException interrupted) {
            controls.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
