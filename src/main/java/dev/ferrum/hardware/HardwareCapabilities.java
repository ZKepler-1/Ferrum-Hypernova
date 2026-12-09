package dev.ferrum.hardware;

import java.nio.ByteOrder;
import java.util.Locale;

/**
 * Immutable snapshot of host hardware and JVM runtime capabilities.
 */
public record HardwareCapabilities(
        OsType os,
        ArchType arch,
        String osName,
        String osArch,
        int logicalProcessors,
        long maxHeapBytes,
        boolean littleEndian,
        int javaFeatureVersion,
        String jvmName
) {
    public enum OsType { WINDOWS, LINUX, MACOS, OTHER }
    public enum ArchType { X86_64, AARCH64, OTHER }

    public static HardwareCapabilities detect() {
        String osName = System.getProperty("os.name", "unknown");
        String osArch = System.getProperty("os.arch", "unknown");
        return new HardwareCapabilities(
                classifyOs(osName),
                classifyArch(osArch),
                osName,
                osArch,
                Math.max(1, Runtime.getRuntime().availableProcessors()),
                Runtime.getRuntime().maxMemory(),
                ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN,
                Runtime.version().feature(),
                System.getProperty("java.vm.name", "unknown")
        );
    }

    public String platformTriple() {
        String o = switch (os) {
            case WINDOWS -> "windows";
            case LINUX -> "linux";
            case MACOS -> "macos";
            case OTHER -> "unknown";
        };
        String a = switch (arch) {
            case X86_64 -> "x86_64";
            case AARCH64 -> "aarch64";
            case OTHER -> "unknown";
        };
        return o + "-" + a;
    }

    public String nativeLibraryFileName(String baseName) {
        return switch (os) {
            case WINDOWS -> baseName + ".dll";
            case LINUX -> "lib" + baseName + ".so";
            case MACOS -> "lib" + baseName + ".dylib";
            case OTHER -> null;
        };
    }

    public int recommendedWorkerThreads() {
        if (logicalProcessors <= 2) return 1;
        if (logicalProcessors <= 4) return 2;
        return Math.min(4, Math.max(2, logicalProcessors / 4));
    }

    public String summary() {
        return String.format(Locale.ROOT,
                "%s (%s) | %d logical CPUs | max heap %.0f MiB | Java %d (%s)",
                platformTriple(), osName, logicalProcessors,
                maxHeapBytes / (1024.0 * 1024.0), javaFeatureVersion, jvmName);
    }

    public static OsType classifyOs(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("win")) return OsType.WINDOWS;
        if (lower.contains("linux")) return OsType.LINUX;
        if (lower.contains("mac") || lower.contains("darwin")) return OsType.MACOS;
        return OsType.OTHER;
    }

    public static ArchType classifyArch(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.equals("amd64") || lower.equals("x86_64") || lower.equals("x64")) return ArchType.X86_64;
        if (lower.equals("aarch64") || lower.equals("arm64")) return ArchType.AARCH64;
        return ArchType.OTHER;
    }
}
