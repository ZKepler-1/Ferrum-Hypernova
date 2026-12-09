package dev.ferrum.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Predictable, fault-isolated lifecycle registry for Ferrum modules.
 */
public final class ModuleRegistry {
    public enum State { REGISTERED, ACTIVE, SKIPPED, FAILED, STOPPED }

    public record Status(String id, State state, String detail) {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Core");

    private final Map<String, FerrumModule> modules = new LinkedHashMap<>();
    private final Map<String, Status> statuses = new LinkedHashMap<>();

    public synchronized void register(FerrumModule module) {
        if (modules.containsKey(module.id())) {
            throw new IllegalArgumentException("Duplicate module id: " + module.id());
        }
        modules.put(module.id(), module);
        statuses.put(module.id(), new Status(module.id(), State.REGISTERED, "registered"));
    }

    public synchronized void startAll(FerrumKernel kernel) {
        for (FerrumModule module : modules.values()) {
            Status current = statuses.get(module.id());
            if (current != null && current.state() == State.ACTIVE) {
                continue;
            }
            try {
                if (!module.shouldEnable(kernel)) {
                    statuses.put(module.id(), new Status(module.id(), State.SKIPPED, "disabled by config or compatibility"));
                    continue;
                }
                module.start(kernel);
                statuses.put(module.id(), new Status(module.id(), State.ACTIVE, "running"));
            } catch (Throwable t) {
                statuses.put(module.id(), new Status(module.id(), State.FAILED, t.getClass().getSimpleName() + ": " + t.getMessage()));
                LOGGER.error("[Ferrum] Module '{}' failed to start — isolated and disabled", module.id(), t);
            }
        }
    }

    public synchronized void stopAll() {
        List<FerrumModule> ordered = new ArrayList<>(modules.values());
        Collections.reverse(ordered);
        for (FerrumModule module : ordered) {
            Status current = statuses.get(module.id());
            if (current == null || current.state() != State.ACTIVE) {
                continue;
            }
            try {
                module.stop();
                statuses.put(module.id(), new Status(module.id(), State.STOPPED, "stopped"));
            } catch (Throwable t) {
                LOGGER.warn("[Ferrum] Module '{}' threw during shutdown", module.id(), t);
            }
        }
    }

    public synchronized List<Status> statuses() {
        return List.copyOf(statuses.values());
    }

    public synchronized long countByState(State state) {
        return statuses.values().stream().filter(s -> s.state() == state).count();
    }
}
