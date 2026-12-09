package dev.ferrum.mixin;

import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

/**
 * Eliminates per-sample {@code ImmutableCollections$ListItr} allocations inside
 * {@link Beardifier#sampleValueUnchecked(int, int, int)} (~1.4% of steady-state flight allocations
 * in JFR) via indexed random-access loops. Preserves 0-ULP identical float accumulation order.
 */
@Mixin(Beardifier.class)
public abstract class BeardifierWorldgenMixin {
    @Shadow @Final private List<Beardifier.Rigid> pieces;
    @Shadow @Final private List<JigsawJunction> junctions;

    @Shadow
    private static float getBuryContribution(float dx, float dy, float dz) {
        throw new AssertionError();
    }

    @Shadow
    private static float getBeardContribution(int dx, int dy, int dz, int yToGround) {
        throw new AssertionError();
    }

    /**
     * @author Ferrum Hypernova
     * @reason Indexed loops over RandomAccess immutable lists eliminate two iterator allocations per density sample (0-ULP exact).
     */
    @Overwrite
    private float sampleValueUnchecked(int x, int y, int z) {
        float acc = 0.0f;
        List<Beardifier.Rigid> pieceList = this.pieces;
        for (int i = 0, n = pieceList.size(); i < n; i++) {
            Beardifier.Rigid rigid = pieceList.get(i);
            BoundingBox box = rigid.box();
            int groundY = box.minY() + rigid.groundLevelDelta();
            int yToGround = y - groundY;
            int dx = Math.max(0, Math.max(box.minX() - x, x - box.maxX()));
            int dz = Math.max(0, Math.max(box.minZ() - z, z - box.maxZ()));
            float contrib = switch (rigid.terrainAdjustment()) {
                case NONE -> 0.0f;
                case BURY -> getBuryContribution((float) dx, (float) yToGround / 2.0f, (float) dz);
                case BEARD_THIN -> getBeardContribution(dx, yToGround, dz, yToGround) * 0.8f;
                case BEARD_BOX -> {
                    int dy = Math.max(0, Math.max(groundY - y, y - box.maxY()));
                    yield getBeardContribution(dx, dy, dz, yToGround) * 0.8f;
                }
                case ENCAPSULATE -> {
                    int dy = Math.max(0, Math.max(box.minY() - y, y - box.maxY()));
                    yield getBuryContribution((float) dx / 2.0f, (float) dy / 2.0f, (float) dz / 2.0f) * 0.8f;
                }
            };
            acc += contrib;
        }
        List<JigsawJunction> junctionList = this.junctions;
        for (int i = 0, n = junctionList.size(); i < n; i++) {
            JigsawJunction junction = junctionList.get(i);
            int dx = x - junction.getSourceX();
            int dy = y - junction.getSourceGroundY();
            int dz = z - junction.getSourceZ();
            acc += getBeardContribution(dx, dy, dz, dy) * 0.4f;
        }
        return acc;
    }
}
