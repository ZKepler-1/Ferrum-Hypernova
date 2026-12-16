package dev.ferrum.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ferrum.hardware.HardwareCapabilities;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FerrumMetadataAndDiagnosticsTest {

    @Test
    void systemReportFormatterHandlesUninitializedKernelGracefully() {
        String entry = FerrumDiagnostics.formatSystemReportEntry();
        assertNotNull(entry);
        assertTrue(entry.contains(FerrumKernel.VERSION));
        assertFalse(entry.isBlank());
    }

    @Test
    void iconIs512x512Png() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/assets/ferrum/icon.png")) {
            assertNotNull(in, "Missing assets/ferrum/icon.png");
            BufferedImage img = ImageIO.read(in);
            assertNotNull(img, "icon.png is not a valid PNG");
            assertEquals(512, img.getWidth());
            assertEquals(512, img.getHeight());
        }
    }

    @Test
    void localizationFilesHaveMatchingKeysAndNonBlankValues() throws IOException {
        JsonObject en = readLang("/assets/ferrum/lang/en_us.json");
        JsonObject pt = readLang("/assets/ferrum/lang/pt_br.json");
        Set<String> enKeys = en.keySet();
        Set<String> ptKeys = pt.keySet();
        assertFalse(enKeys.isEmpty());
        assertEquals(enKeys, ptKeys, "en_us.json and pt_br.json translation keys must match exactly");
        for (String key : enKeys) {
            assertFalse(en.get(key).getAsString().isBlank(), "Blank en_us value for " + key);
            assertFalse(pt.get(key).getAsString().isBlank(), "Blank pt_br value for " + key);
        }
    }

    @Test
    void hardwareCapabilitiesMapAllReleasePlatformTriples() {
        assertTriple("Windows 11", "amd64", "windows-x86_64", "ferrum_bridge.dll");
        assertTriple("Linux", "x86_64", "linux-x86_64", "libferrum_bridge.so");
        assertTriple("Linux", "aarch64", "linux-aarch64", "libferrum_bridge.so");
        assertTriple("Mac OS X", "aarch64", "macos-aarch64", "libferrum_bridge.dylib");
        assertTriple("Mac OS X", "arm64", "macos-aarch64", "libferrum_bridge.dylib");
        assertTriple("Mac OS X", "x86_64", "macos-x86_64", "libferrum_bridge.dylib");

        HardwareCapabilities unknown = new HardwareCapabilities(
                HardwareCapabilities.classifyOs("FreeBSD"),
                HardwareCapabilities.classifyArch("riscv64"),
                "FreeBSD", "riscv64", 4, 2L * 1024 * 1024 * 1024, true, 25, "OpenJDK"
        );
        assertEquals("unknown-unknown", unknown.platformTriple());
        assertNull(unknown.nativeLibraryFileName("ferrum_bridge"));
    }

    private static void assertTriple(String osName, String osArch, String expectedTriple, String expectedLib) {
        HardwareCapabilities hw = new HardwareCapabilities(
                HardwareCapabilities.classifyOs(osName),
                HardwareCapabilities.classifyArch(osArch),
                osName, osArch, 8, 2L * 1024 * 1024 * 1024, true, 25, "OpenJDK"
        );
        assertEquals(expectedTriple, hw.platformTriple());
        assertEquals(expectedLib, hw.nativeLibraryFileName("ferrum_bridge"));
    }

    private static JsonObject readLang(String resource) throws IOException {
        try (InputStream in = FerrumMetadataAndDiagnosticsTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "Missing lang resource: " + resource);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
