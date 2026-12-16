package dev.ferrum.nativebridge;

import dev.ferrum.hardware.HardwareCapabilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Optional Rust FFM (Java 25 Foreign Function & Memory) acceleration bridge.
 *
 * Uses standard safepoint-safe downcalls backed by bounded per-thread Arena.ofAuto()
 * off-heap scratch buffers (avoiding Linker.Option.critical(true) heap pinning and G1GC
 * Eden pinning spikes under concurrent chunk generation).
 *
 * Never mandatory: any load, permission (--enable-native-access), or ABI failure
 * transparently falls back to the 0-ULP bit-exact Java engine.
 */
public final class NativeBridge implements AutoCloseable {
    public static final int EXPECTED_ABI_VERSION = 3;
    private static final String LIB_BASE_NAME = "ferrum_bridge";
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Native");

    public static final int FEAT_SSE2 = 1 << 0;
    public static final int FEAT_AVX = 1 << 1;
    public static final int FEAT_AVX2 = 1 << 2;
    public static final int FEAT_FMA = 1 << 3;
    public static final int FEAT_POPCNT = 1 << 4;
    public static final int FEAT_NEON = 1 << 5;

    private final HardwareCapabilities hardware;
    private volatile boolean loaded = false;
    private volatile int abiVersion = 0;
    private volatile int cpuFeatures = 0;
    private volatile String status = "Not initialized";

    private Arena arena;
    private Path extractedFile;
    private Path extractedDir;

    private MethodHandle mhPerlinAddVolume;
    private MethodHandle mhSmearedPerlinAddVolume;
    private MethodHandle mhPerlinStackAddVolume;

    /**
     * Bounded per-thread reusable off-heap scratch buffers (Arena.ofAuto -> GC reclaimed when thread exits).
     * Eliminates G1GC region pinning (JEP 423) and safepoint delays caused by Linker.Option.critical(true)
     * when 10+ parallel chunk worker threads run native AVX2 noise concurrently.
     */
    private static volatile int maxRetainedScratchFloats = 32_768; // 128 KiB default cap per worker thread

    public static void configureScratchCapBytes(int maxBytes) {
        int clamped = Math.max(32 * 1024, Math.min(256 * 1024, maxBytes));
        maxRetainedScratchFloats = clamped / 4;
    }

    public static int configuredScratchCapBytes() {
        return maxRetainedScratchFloats * 4;
    }

    private static final class OffHeapScratch {
        MemorySegment floatBuf = Arena.ofAuto().allocate(4096L * 4L, 64L);
        int floatCap = 4096;
        final MemorySegment permBuf = Arena.ofAuto().allocate(256L, 64L);

        MemorySegment ensureFloats(int required) {
            if (required <= floatCap) {
                return floatBuf;
            }
            int capLimit = maxRetainedScratchFloats;
            if (required > capLimit) {
                return Arena.ofAuto().allocate((long) required * 4L, 64L);
            }
            int newCap = Math.min(capLimit, Math.max(required, floatCap << 1));
            floatBuf = Arena.ofAuto().allocate((long) newCap * 4L, 64L);
            floatCap = newCap;
            return floatBuf;
        }
    }

    private static final ThreadLocal<OffHeapScratch> SCRATCH = ThreadLocal.withInitial(OffHeapScratch::new);

    public NativeBridge(HardwareCapabilities hardware) {
        this.hardware = hardware;
    }

    public synchronized void initialize(boolean enabled) {
        initialize(enabled, LIB_BASE_NAME);
    }

    /**
     * Package/test overload permitting simulation of missing native library for fallback validation.
     */
    public synchronized void initialize(boolean enabled, String baseNameOverride) {
        if (!enabled) {
            loaded = false;
            status = "Disabled by config (Java fallback active)";
            LOGGER.info("[Ferrum/Native] {}", status);
            return;
        }
        String fileName = hardware.nativeLibraryFileName(baseNameOverride);
        if (fileName == null) {
            loaded = false;
            status = "Unsupported OS " + hardware.osName() + " (Java fallback active)";
            LOGGER.info("[Ferrum/Native] {}", status);
            return;
        }

        String resourcePath = "/natives/" + hardware.platformTriple() + "/" + fileName;
        try (InputStream in = NativeBridge.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                loaded = false;
                status = "No bundled native library at " + resourcePath + " (Java fallback active)";
                LOGGER.info("[Ferrum/Native] {}", status);
                return;
            }

            byte[] dllBytes = in.readAllBytes();
            String digest = sha256Prefix(dllBytes);
            extractedDir = Path.of(System.getProperty("java.io.tmpdir"), "ferrum-hypernova-native",
                    hardware.platformTriple() + "-v" + EXPECTED_ABI_VERSION + "-" + digest);
            Files.createDirectories(extractedDir);
            extractedFile = extractedDir.resolve(fileName);
            if (!Files.exists(extractedFile) || Files.size(extractedFile) != dllBytes.length) {
                Path tmp = extractedDir.resolve(fileName + "." + ProcessHandle.current().pid() + ".tmp");
                Files.write(tmp, dllBytes);
                try {
                    Files.move(tmp, extractedFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (Throwable moveEx) {
                    if (!Files.exists(extractedFile)) {
                        Files.move(tmp, extractedFile, StandardCopyOption.REPLACE_EXISTING);
                    } else {
                        Files.deleteIfExists(tmp);
                    }
                }
            }

            this.arena = Arena.ofShared();
            SymbolLookup lookup = SymbolLookup.libraryLookup(extractedFile, arena);
            Linker linker = Linker.nativeLinker();

            MethodHandle mhAbi = linker.downcallHandle(
                    lookup.find("ferrum_abi_version").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT)
            );
            int abi = (int) mhAbi.invokeExact();
            if (abi != EXPECTED_ABI_VERSION) {
                throw new IllegalStateException("ABI mismatch: expected v" + EXPECTED_ABI_VERSION + ", got v" + abi);
            }

            MethodHandle mhFeatures = linker.downcallHandle(
                    lookup.find("ferrum_cpu_features").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT)
            );
            int feats = (int) mhFeatures.invokeExact();

            // Standard safepoint-safe downcalls backed by thread-local off-heap scratch segments:
            // zero G1GC region pinning and zero render-thread safepoint stall under parallel worldgen.
            this.mhPerlinAddVolume = linker.downcallHandle(
                    lookup.find("ferrum_perlin_add_volume").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,    // out_ptr (off-heap float scratch)
                            ValueLayout.JAVA_INT,   // out_len
                            ValueLayout.ADDRESS,    // perms_ptr (off-heap byte[256])
                            ValueLayout.JAVA_DOUBLE, // offset_x
                            ValueLayout.JAVA_DOUBLE, // offset_y
                            ValueLayout.JAVA_DOUBLE, // offset_z
                            ValueLayout.JAVA_INT,   // min_x
                            ValueLayout.JAVA_INT,   // min_y
                            ValueLayout.JAVA_INT,   // min_z
                            ValueLayout.JAVA_INT,   // step_x
                            ValueLayout.JAVA_INT,   // step_y
                            ValueLayout.JAVA_INT,   // step_z
                            ValueLayout.JAVA_INT,   // size_x
                            ValueLayout.JAVA_INT,   // size_y
                            ValueLayout.JAVA_INT,   // size_z
                            ValueLayout.JAVA_DOUBLE, // xz_scale
                            ValueLayout.JAVA_DOUBLE, // y_scale
                            ValueLayout.JAVA_FLOAT  // amplitude
                    )
            );

            this.mhSmearedPerlinAddVolume = linker.downcallHandle(
                    lookup.find("ferrum_smeared_perlin_add_volume").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,     // out_ptr
                            ValueLayout.JAVA_INT,    // out_len
                            ValueLayout.ADDRESS,     // perms_ptr
                            ValueLayout.JAVA_DOUBLE, // offset_x
                            ValueLayout.JAVA_DOUBLE, // offset_y
                            ValueLayout.JAVA_DOUBLE, // offset_z
                            ValueLayout.JAVA_DOUBLE, // fudge_y_scale
                            ValueLayout.JAVA_INT,    // min_x
                            ValueLayout.JAVA_INT,    // min_y
                            ValueLayout.JAVA_INT,    // min_z
                            ValueLayout.JAVA_INT,    // step_x
                            ValueLayout.JAVA_INT,    // step_y
                            ValueLayout.JAVA_INT,    // step_z
                            ValueLayout.JAVA_INT,    // size_x
                            ValueLayout.JAVA_INT,    // size_y
                            ValueLayout.JAVA_INT,    // size_z
                            ValueLayout.JAVA_DOUBLE, // xz_scale
                            ValueLayout.JAVA_DOUBLE, // y_scale
                            ValueLayout.JAVA_FLOAT   // amplitude
                    )
            );

            this.mhPerlinStackAddVolume = linker.downcallHandle(
                    lookup.find("ferrum_perlin_stack_add_volume").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,    // out_ptr (off-heap float scratch)
                            ValueLayout.JAVA_INT,   // out_len
                            ValueLayout.JAVA_INT,   // layer_count
                            ValueLayout.ADDRESS,    // perms_ptr (off-heap)
                            ValueLayout.ADDRESS,    // offsets_ptr (off-heap)
                            ValueLayout.ADDRESS,    // freqs_ptr (off-heap)
                            ValueLayout.ADDRESS,    // amps_ptr (off-heap)
                            ValueLayout.JAVA_INT,   // min_x
                            ValueLayout.JAVA_INT,   // min_y
                            ValueLayout.JAVA_INT,   // min_z
                            ValueLayout.JAVA_INT,   // step_x
                            ValueLayout.JAVA_INT,   // step_y
                            ValueLayout.JAVA_INT,   // step_z
                            ValueLayout.JAVA_INT,   // size_x
                            ValueLayout.JAVA_INT,   // size_y
                            ValueLayout.JAVA_INT,   // size_z
                            ValueLayout.JAVA_DOUBLE, // xz_scale
                            ValueLayout.JAVA_DOUBLE, // y_scale
                            ValueLayout.JAVA_FLOAT  // base_amplitude
                    )
            );

            this.abiVersion = abi;
            this.cpuFeatures = feats;
            this.loaded = true;
            this.status = "Loaded Rust FFM ABI v" + abi + " (" + hardware.platformTriple() + ", features=" + formatFeatures(feats) + ")";
            LOGGER.info("[Ferrum/Native] {}", status);
        } catch (Throwable t) {
            this.loaded = false;
            this.mhPerlinAddVolume = null;
            this.mhSmearedPerlinAddVolume = null;
            this.mhPerlinStackAddVolume = null;
            closeQuietly();
            this.status = "Unavailable (" + t.getClass().getSimpleName() + ": " + t.getMessage() + "), Java fallback active";
            LOGGER.warn("[Ferrum/Native] {}", status);
        }
    }

    public boolean addPerlinVolume(
            float[] out,
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        MethodHandle mh = this.mhPerlinAddVolume;
        if (!loaded || mh == null || perms.length < 256) {
            return false;
        }
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return sizeX == 0 || sizeY == 0 || sizeZ == 0;
        }
        long totalL = (long) sizeX * (long) sizeY * (long) sizeZ;
        if (totalL > out.length) {
            return false;
        }
        int total = (int) totalL;
        try {
            OffHeapScratch scratch = SCRATCH.get();
            MemorySegment fSeg = scratch.ensureFloats(total);
            MemorySegment.copy(out, 0, fSeg, ValueLayout.JAVA_FLOAT, 0L, total);
            MemorySegment.copy(perms, 0, scratch.permBuf, ValueLayout.JAVA_BYTE, 0L, 256);
            int rc = (int) mh.invokeExact(
                    fSeg, total,
                    scratch.permBuf,
                    offsetX, offsetY, offsetZ,
                    minX, minY, minZ,
                    stepX, stepY, stepZ,
                    sizeX, sizeY, sizeZ,
                    xzScale, yScale, amplitude
            );
            if (rc == 0) {
                MemorySegment.copy(fSeg, ValueLayout.JAVA_FLOAT, 0L, out, 0, total);
                return true;
            }
            return false;
        } catch (Throwable t) {
            LOGGER.warn("[Ferrum/Native] addPerlinVolume failed — disabling native path: {}", t.getMessage());
            loaded = false;
            return false;
        }
    }

    public boolean addSmearedPerlinVolume(
            float[] out,
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            double fudgeYScale,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        MethodHandle mh = this.mhSmearedPerlinAddVolume;
        if (!loaded || mh == null || perms.length < 256 || fudgeYScale == 0.0 || !Double.isFinite(fudgeYScale)) {
            return false;
        }
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return sizeX == 0 || sizeY == 0 || sizeZ == 0;
        }
        long totalL = (long) sizeX * (long) sizeY * (long) sizeZ;
        if (totalL > out.length) {
            return false;
        }
        int total = (int) totalL;
        try {
            OffHeapScratch scratch = SCRATCH.get();
            MemorySegment fSeg = scratch.ensureFloats(total);
            MemorySegment.copy(out, 0, fSeg, ValueLayout.JAVA_FLOAT, 0L, total);
            MemorySegment.copy(perms, 0, scratch.permBuf, ValueLayout.JAVA_BYTE, 0L, 256);
            int rc = (int) mh.invokeExact(
                    fSeg, total,
                    scratch.permBuf,
                    offsetX, offsetY, offsetZ,
                    fudgeYScale,
                    minX, minY, minZ,
                    stepX, stepY, stepZ,
                    sizeX, sizeY, sizeZ,
                    xzScale, yScale, amplitude
            );
            if (rc == 0) {
                MemorySegment.copy(fSeg, ValueLayout.JAVA_FLOAT, 0L, out, 0, total);
                return true;
            }
            return false;
        } catch (Throwable t) {
            LOGGER.warn("[Ferrum/Native] addSmearedPerlinVolume failed — disabling native path: {}", t.getMessage());
            loaded = false;
            return false;
        }
    }

    public boolean addPerlinStackVolume(
            float[] out,
            int layerCount,
            MemorySegment permsSeg,
            MemorySegment offsetsSeg,
            MemorySegment freqsSeg,
            MemorySegment ampsSeg,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float baseAmplitude
    ) {
        MethodHandle mh = this.mhPerlinStackAddVolume;
        if (!loaded || mh == null) {
            return false;
        }
        if (layerCount <= 0 || sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return layerCount >= 0 && sizeX >= 0 && sizeY >= 0 && sizeZ >= 0;
        }
        long totalL = (long) sizeX * (long) sizeY * (long) sizeZ;
        if (totalL > out.length) {
            return false;
        }
        int total = (int) totalL;
        try {
            OffHeapScratch scratch = SCRATCH.get();
            MemorySegment fSeg = scratch.ensureFloats(total);
            MemorySegment.copy(out, 0, fSeg, ValueLayout.JAVA_FLOAT, 0L, total);
            int rc = (int) mh.invokeExact(
                    fSeg, total,
                    layerCount,
                    permsSeg, offsetsSeg, freqsSeg, ampsSeg,
                    minX, minY, minZ,
                    stepX, stepY, stepZ,
                    sizeX, sizeY, sizeZ,
                    xzScale, yScale, baseAmplitude
            );
            if (rc == 0) {
                MemorySegment.copy(fSeg, ValueLayout.JAVA_FLOAT, 0L, out, 0, total);
                return true;
            }
            return false;
        } catch (Throwable t) {
            LOGGER.warn("[Ferrum/Native] addPerlinStackVolume failed — disabling native path: {}", t.getMessage());
            loaded = false;
            return false;
        }
    }

    public boolean isLoaded() { return loaded; }
    public int abiVersion() { return abiVersion; }
    public int cpuFeatures() { return cpuFeatures; }
    public boolean hasAvx2() { return (cpuFeatures & FEAT_AVX2) != 0; }
    public String status() { return status; }

    public static String formatFeatures(int mask) {
        StringBuilder sb = new StringBuilder();
        if ((mask & FEAT_SSE2) != 0) sb.append("SSE2 ");
        if ((mask & FEAT_AVX) != 0) sb.append("AVX ");
        if ((mask & FEAT_AVX2) != 0) sb.append("AVX2 ");
        if ((mask & FEAT_FMA) != 0) sb.append("FMA ");
        if ((mask & FEAT_POPCNT) != 0) sb.append("POPCNT ");
        if ((mask & FEAT_NEON) != 0) sb.append("NEON ");
        return sb.isEmpty() ? "SCALAR" : sb.toString().trim();
    }

    private static String sha256Prefix(byte[] bytes) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(Character.forDigit((hash[i] >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(hash[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(java.util.Arrays.hashCode(bytes));
        }
    }

    private void closeQuietly() {
        if (arena != null) {
            try { arena.close(); } catch (Throwable ignored) {}
            arena = null;
        }
    }

    @Override
    public synchronized void close() {
        loaded = false;
        mhPerlinAddVolume = null;
        mhSmearedPerlinAddVolume = null;
        mhPerlinStackAddVolume = null;
        closeQuietly();
    }
}
