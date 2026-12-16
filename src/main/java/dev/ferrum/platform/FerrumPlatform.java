package dev.ferrum.platform;

import java.nio.file.Path;
import java.util.Optional;
import java.util.ServiceLoader;

/**
 * Loader-agnostic platform abstraction shared between Fabric and NeoForge builds.
 *
 * <p>Resolves via {@link ServiceLoader} first, with a reflection fallback so early Sponge Mixin
 * plugin execution ({@code IMixinConfigPlugin#onLoad}) and standalone JUnit tests work seamlessly
 * across both mod loaders without compile-time loader coupling in the shared core.
 */
public final class FerrumPlatform {
    public interface Adapter {
        String loaderName();
        boolean isModLoaded(String modId);
        String modVersion(String modId);
        Path configDir();
        Path gameDir();
    }

    private static volatile Adapter instance;

    private FerrumPlatform() {}

    public static void register(Adapter adapter) {
        if (adapter != null) {
            instance = adapter;
        }
    }

    public static Adapter get() {
        Adapter cached = instance;
        if (cached != null) {
            return cached;
        }
        synchronized (FerrumPlatform.class) {
            if (instance != null) {
                return instance;
            }
            ServiceLoader<Adapter> loader = ServiceLoader.load(Adapter.class, Adapter.class.getClassLoader());
            for (Adapter found : loader) {
                instance = found;
                return found;
            }
            Adapter probed = probeReflective();
            instance = probed;
            return probed;
        }
    }

    private static Adapter probeReflective() {
        try {
            Class<?> fl = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object flInst = fl.getMethod("getInstance").invoke(null);
            return new ReflectiveFabricAdapter(fl, flInst);
        } catch (Throwable ignored) {}

        try {
            Class<?> lml = Class.forName("net.neoforged.fml.loading.LoadingModList");
            Class<?> fmlPaths = Class.forName("net.neoforged.fml.loading.FMLPaths");
            return new ReflectiveNeoForgeAdapter(lml, fmlPaths);
        } catch (Throwable ignored) {}

        return new FallbackAdapter();
    }

    private static final class ReflectiveFabricAdapter implements Adapter {
        private final Class<?> flClass;
        private final Object flInst;

        ReflectiveFabricAdapter(Class<?> flClass, Object flInst) {
            this.flClass = flClass;
            this.flInst = flInst;
        }

        @Override public String loaderName() { return "Fabric"; }

        @Override
        public boolean isModLoaded(String modId) {
            try {
                return (boolean) flClass.getMethod("isModLoaded", String.class).invoke(flInst, modId);
            } catch (Throwable t) {
                return false;
            }
        }

        @Override
        public String modVersion(String modId) {
            try {
                Optional<?> opt = (Optional<?>) flClass.getMethod("getModContainer", String.class).invoke(flInst, modId);
                if (opt.isEmpty()) return null;
                Object container = opt.get();
                Object meta = container.getClass().getMethod("getMetadata").invoke(container);
                Object ver = meta.getClass().getMethod("getVersion").invoke(meta);
                return String.valueOf(ver.getClass().getMethod("getFriendlyString").invoke(ver));
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public Path configDir() {
            try {
                return (Path) flClass.getMethod("getConfigDir").invoke(flInst);
            } catch (Throwable t) {
                return Path.of("config");
            }
        }

        @Override
        public Path gameDir() {
            try {
                return (Path) flClass.getMethod("getGameDir").invoke(flInst);
            } catch (Throwable t) {
                return Path.of(".");
            }
        }
    }

    private static final class ReflectiveNeoForgeAdapter implements Adapter {
        private final Class<?> lmlClass;
        private final Class<?> fmlPathsClass;

        ReflectiveNeoForgeAdapter(Class<?> lmlClass, Class<?> fmlPathsClass) {
            this.lmlClass = lmlClass;
            this.fmlPathsClass = fmlPathsClass;
        }

        @Override public String loaderName() { return "NeoForge"; }

        @Override
        public boolean isModLoaded(String modId) {
            try {
                Object list = lmlClass.getMethod("get").invoke(null);
                if (list == null) return false;
                return list.getClass().getMethod("getModFileById", String.class).invoke(list, modId) != null;
            } catch (Throwable t) {
                return false;
            }
        }

        @Override
        public String modVersion(String modId) {
            try {
                Object list = lmlClass.getMethod("get").invoke(null);
                if (list == null) return null;
                Object fileInfo = list.getClass().getMethod("getModFileById", String.class).invoke(list, modId);
                if (fileInfo == null) return null;
                Object mods = fileInfo.getClass().getMethod("getMods").invoke(fileInfo);
                if (mods instanceof Iterable<?> it) {
                    for (Object modInfo : it) {
                        Object id = modInfo.getClass().getMethod("getModId").invoke(modInfo);
                        if (modId.equals(id)) {
                            return String.valueOf(modInfo.getClass().getMethod("getVersion").invoke(modInfo));
                        }
                    }
                }
                return "installed";
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public Path configDir() {
            try {
                Object constant = fmlPathsClass.getField("CONFIGDIR").get(null);
                return (Path) constant.getClass().getMethod("get").invoke(constant);
            } catch (Throwable t) {
                return Path.of("config");
            }
        }

        @Override
        public Path gameDir() {
            try {
                Object constant = fmlPathsClass.getField("GAMEDIR").get(null);
                return (Path) constant.getClass().getMethod("get").invoke(constant);
            } catch (Throwable t) {
                return Path.of(".");
            }
        }
    }

    private static final class FallbackAdapter implements Adapter {
        @Override public String loaderName() { return "Standalone"; }
        @Override public boolean isModLoaded(String modId) { return false; }
        @Override public String modVersion(String modId) { return null; }
        @Override public Path configDir() { return Path.of("config"); }
        @Override public Path gameDir() { return Path.of("."); }
    }
}
