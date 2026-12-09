package dev.ferrum.compatibility;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CompatibilityLedgerTest {
    @Test
    void delegatesConflictingCapabilitiesAndKeepsDisjointActive() {
        Map<String, String> mods = Map.of(
                "sodium", "0.9.4+mc26.3",
                "lithium", "0.26.6+mc26.3",
                "ferritecore", "9.0.0"
        );
        CompatibilityLedger ledger = new CompatibilityLedger(mods::get);

        assertEquals(CompatibilityLedger.Decision.DELEGATED, ledger.entry(Capability.CHUNK_RENDER).decision());
        assertEquals("sodium", ledger.entry(Capability.CHUNK_RENDER).owner());
        assertEquals(CompatibilityLedger.Decision.DELEGATED, ledger.entry(Capability.SHAPES_QUERY).decision());
        assertEquals("lithium", ledger.entry(Capability.SHAPES_QUERY).owner());
        // Verified disjoint on MC 26.3: Lithium/FerriteCore do not touch BiomeManager, Climate$RTree,
        // PalettedContainer#reencodeContents, or PalettedContainer#get(int).
        assertEquals(CompatibilityLedger.Decision.FERRUM_ACTIVE, ledger.entry(Capability.BIOME_QUERY).decision());
        assertEquals(CompatibilityLedger.Decision.FERRUM_ACTIVE, ledger.entry(Capability.MEMORY_DEDUP).decision());
        assertEquals(CompatibilityLedger.Decision.FERRUM_ACTIVE, ledger.entry(Capability.CHUNK_LIGHT).decision());

        CompatibilityLedger strict = new CompatibilityLedger(mods::get, true);
        assertEquals(CompatibilityLedger.Decision.DELEGATED, strict.entry(Capability.BIOME_QUERY).decision());
        assertEquals("lithium", strict.entry(Capability.BIOME_QUERY).owner());
        assertEquals(CompatibilityLedger.Decision.DELEGATED, strict.entry(Capability.MEMORY_DEDUP).decision());
        assertEquals("ferritecore", strict.entry(Capability.MEMORY_DEDUP).owner());
    }

    @Test
    void keepsAllActiveOnVanilla() {
        CompatibilityLedger ledger = new CompatibilityLedger(id -> null);
        for (Capability c : Capability.values()) {
            assertTrue(ledger.isFerrumActive(c), "Expected active: " + c);
        }
    }
}
