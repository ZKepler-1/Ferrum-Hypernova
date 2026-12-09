package dev.ferrum.compatibility;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CompatibilityLedgerTest {
    @Test
    void delegatesCapabilitiesToInstalledMods() {
        Map<String, String> mods = Map.of(
                "sodium", "0.9.4-beta.2+mc26.3",
                "lithium", "0.26.4+mc26.3",
                "ferritecore", "9.0.0"
        );
        CompatibilityLedger ledger = new CompatibilityLedger(mods::get);

        assertEquals(CompatibilityLedger.Decision.DELEGATED, ledger.entry(Capability.CHUNK_RENDER).decision());
        assertEquals("sodium", ledger.entry(Capability.CHUNK_RENDER).owner());
        assertEquals(CompatibilityLedger.Decision.DELEGATED, ledger.entry(Capability.SHAPES_QUERY).decision());
        assertEquals("lithium", ledger.entry(Capability.SHAPES_QUERY).owner());
        assertEquals(CompatibilityLedger.Decision.DELEGATED, ledger.entry(Capability.MEMORY_DEDUP).decision());
        assertEquals(CompatibilityLedger.Decision.FERRUM_ACTIVE, ledger.entry(Capability.CHUNK_LIGHT).decision());
    }

    @Test
    void keepsAllActiveOnVanilla() {
        CompatibilityLedger ledger = new CompatibilityLedger(id -> null);
        for (Capability c : Capability.values()) {
            assertTrue(ledger.isFerrumActive(c), "Expected active: " + c);
        }
    }
}
