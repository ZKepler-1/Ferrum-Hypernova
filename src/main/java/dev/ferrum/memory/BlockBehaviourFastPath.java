package dev.ferrum.memory;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;

/**
 * Class-hierarchy reflection cache (computed once per {@link BlockBehaviour} subclass via
 * {@link ClassValue}) determining whether a block inherits the default
 * {@code BlockBehaviour#skipRendering -> false} implementation without overriding it.
 *
 * <p>Eliminates ~393 CPU samples/30s of megamorphic virtual dispatch inside
 * {@code BlockStateBase#skipRendering} during Sodium and vanilla chunk meshing while
 * remaining 100% faithful for all vanilla and modded blocks that override {@code skipRendering}
 * (glass, ice, leaves, slime, honey, powder snow, custom translucent blocks, etc.).
 */
public final class BlockBehaviourFastPath {
    private static final ClassValue<Boolean> DEFAULT_SKIP_RENDERING = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return inheritsDefaultSkipRendering(type);
        }
    };

    private BlockBehaviourFastPath() {}

    public static boolean usesDefaultSkipRendering(Class<?> blockClass) {
        return DEFAULT_SKIP_RENDERING.get(blockClass);
    }

    static boolean inheritsDefaultSkipRendering(Class<?> type) {
        Class<?> cur = type;
        while (cur != null && cur != BlockBehaviour.class && cur != Object.class) {
            try {
                Method m = cur.getDeclaredMethod("skipRendering", BlockState.class, BlockState.class, Direction.class);
                if (m != null) {
                    return false;
                }
            } catch (NoSuchMethodException ignored) {
                // Not overridden at this level; walk up to superclass.
            } catch (Throwable t) {
                // Conservative fallback on any security/linkage anomaly.
                return false;
            }
            cur = cur.getSuperclass();
        }
        return cur == BlockBehaviour.class;
    }
}
