package dev.ferrum.compatibility;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Authoritative compatibility ownership table.
 * Ferrum delegates capabilities already owned by installed optimization mods
 * so mixins never compete with or duplicate Sodium, Lithium, FerriteCore, etc.
 */
public final class CompatibilityLedger {
    public enum Decision {
        FERRUM_ACTIVE,
        DELEGATED,
        DISABLED_BY_CONFIG,
        DISABLED_FOR_SAFETY
    }

    public record Entry(Capability capability, Decision decision, String owner, String reason) {}

    private static final String[] TRACKED_MODS = {
            "sodium", "embeddium", "lithium", "ferritecore", "iris",
            "immediatelyfast", "entityculling", "c2me", "scalablelux", "starlight", "moonrise"
    };

    private final Map<String, String> detectedMods = new LinkedHashMap<>();
    private final EnumMap<Capability, Entry> entries = new EnumMap<>(Capability.class);

    private final boolean strictDelegation;

    public CompatibilityLedger(Function<String, String> modVersionLookup) {
        this(modVersionLookup, false);
    }

    public CompatibilityLedger(Function<String, String> modVersionLookup, boolean strictDelegation) {
        this.strictDelegation = strictDelegation;
        for (String modId : TRACKED_MODS) {
            String ver = modVersionLookup.apply(modId);
            if (ver != null) {
                detectedMods.put(modId, ver);
            }
        }
        resolveDefaults();
    }

    private void resolveDefaults() {
        assignFirst(Capability.CHUNK_RENDER, new String[]{"sodium", "embeddium"}, "external chunk renderer");
        assign(Capability.SHAPES_QUERY, "lithium", "specialized VoxelShape math");
        assignDisjoint(Capability.BIOME_QUERY, "lithium",
                "strict delegation enabled",
                "disjoint from lithium on MC 26.3 (BiomeManager/Climate$RTree untouched)");
        assignFirst(Capability.CHUNK_LIGHT, new String[]{"scalablelux", "starlight", "moonrise"}, "external light engine");
        assign(Capability.ENTITY_SIMULATION, "lithium", "server entity tick/AI optimizations");
        assign(Capability.FLUID_SIMULATION, "lithium", "fluid tick/flow optimizations");
        assignDisjoint(Capability.MEMORY_DEDUP, "ferritecore",
                "strict delegation enabled",
                "disjoint from ferritecore on MC 26.3 (reencodeContents/get untouched)");
        assign(Capability.SHADER_PIPELINE, "iris", "shader pipeline");
        assign(Capability.IMMEDIATE_RENDER, "immediatelyfast", "immediate-mode draw batching");
        assign(Capability.ENTITY_CULLING, "entityculling", "async entity/block-entity occlusion culling");
        assign(Capability.ASYNC_CHUNK_IO, "c2me", "parallel chunk generation scheduler");
    }

    private void assignDisjoint(Capability cap, String modId, String strictReason, String activeReason) {
        if (detectedMods.containsKey(modId)) {
            if (strictDelegation) {
                entries.put(cap, new Entry(cap, Decision.DELEGATED, modId, strictReason));
            } else {
                entries.put(cap, new Entry(cap, Decision.FERRUM_ACTIVE, "ferrum", activeReason));
            }
        } else {
            entries.put(cap, new Entry(cap, Decision.FERRUM_ACTIVE, "ferrum", "no conflicting mod detected"));
        }
    }

    private void assign(Capability cap, String modId, String reason) {
        if (detectedMods.containsKey(modId)) {
            entries.put(cap, new Entry(cap, Decision.DELEGATED, modId, reason));
        } else {
            entries.put(cap, new Entry(cap, Decision.FERRUM_ACTIVE, "ferrum", "no conflicting mod detected"));
        }
    }

    private void assignFirst(Capability cap, String[] modIds, String reason) {
        for (String modId : modIds) {
            if (detectedMods.containsKey(modId)) {
                entries.put(cap, new Entry(cap, Decision.DELEGATED, modId, reason));
                return;
            }
        }
        entries.put(cap, new Entry(cap, Decision.FERRUM_ACTIVE, "ferrum", "no conflicting mod detected"));
    }

    public void overrideDecision(Capability cap, Decision decision, String owner, String reason) {
        entries.put(cap, new Entry(cap, decision, owner, reason));
    }

    public boolean isFerrumActive(Capability cap) {
        Entry e = entries.get(cap);
        return e != null && e.decision() == Decision.FERRUM_ACTIVE;
    }

    public boolean isModPresent(String modId) {
        return detectedMods.containsKey(modId);
    }

    public Entry entry(Capability cap) {
        return entries.get(cap);
    }

    public Map<Capability, Entry> entries() {
        return Collections.unmodifiableMap(entries);
    }

    public Map<String, String> detectedMods() {
        return Collections.unmodifiableMap(detectedMods);
    }
}
