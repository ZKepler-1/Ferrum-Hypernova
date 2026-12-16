package dev.ferrum.platform;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Architectural guardrail enforcing that 100% of shared core code ({@code src/main/java} and
 * {@code src/client/java}) remains completely decoupled from Fabric Loader, Fabric API, Mod Menu,
 * and NeoForge APIs so both loader builds share a single zero-duplication core.
 */
class MultiLoaderIsolationTest {

    @Test
    void sharedCoreHasZeroLoaderSpecificImports() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path root : List.of(Path.of("src/main/java"), Path.of("src/client/java"))) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                List<Path> javaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
                assertFalse(javaFiles.isEmpty(), "Expected Java sources in " + root);
                for (Path file : javaFiles) {
                    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                    for (int i = 0; i < lines.size(); i++) {
                        String trimmed = lines.get(i).trim();
                        if (trimmed.startsWith("import net.fabricmc.")
                                || trimmed.startsWith("import net.neoforged.")
                                || trimmed.startsWith("import com.terraformersmc.")) {
                            violations.add(file + ":" + (i + 1) + " -> " + trimmed);
                        }
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Shared core must not import loader-specific APIs:\n" + String.join("\n", violations));
    }

    @Test
    void platformResolvesGracefullyWithoutThrowing() {
        FerrumPlatform.Adapter adapter = FerrumPlatform.get();
        assertNotNull(adapter);
        assertNotNull(adapter.loaderName());
        assertNotNull(adapter.configDir());
        assertNotNull(adapter.gameDir());
        assertFalse(adapter.isModLoaded("nonexistent_ferrum_probe_mod_xyz"));
        assertNull(adapter.modVersion("nonexistent_ferrum_probe_mod_xyz"));
    }
}
