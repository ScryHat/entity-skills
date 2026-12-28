package com.scryhat.entityskills.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.scryhat.entityskills.Warning;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Immutable render snapshot: never access the live world from the submit callback. */
public record GroundWarning(List<Tile> tiles, float size) {
    public static final GroundWarning EMPTY = new GroundWarning(List.of(), 0);
    public record Tile(float x, float y, float z, int color) {}
    public interface State {
        GroundWarning entitySkills$mesh();
        void entitySkills$mesh(GroundWarning mesh);
    }

    public static GroundWarning extract(LivingEntity caster, Warning warning, float partial) {
        long age = caster.level().getGameTime() - warning.start();
        if (!caster.isAlive() || warning.ticks() <= 0 || age >= warning.ticks()) return EMPTY;
        float fraction = Math.clamp((age + partial) / warning.ticks(), 0, 1);
        var origin = caster.getPosition(partial);
        var eyes = caster.getEyePosition(partial);
        var direction = Vec3.directionFromRotation(0, warning.yaw());
        double threshold = Math.cos(Math.toRadians(warning.arc() / 2));
        float radius = warning.radius();
        // Bound the terrain queries even when a datapack specifies a very large area.
        int half = Math.clamp((int)Math.ceil(radius * 4), 1, 24);
        float size = radius / half;
        var tiles = new ArrayList<Tile>();
        for (int row = -half; row < half; row++) {
            for (int column = -half; column < half; column++) {
                float x = (column + 0.5f) * size;
                float z = (row + 0.5f) * size;
                double distance = Math.hypot(x, z);
                if (distance > radius || x * direction.x + z * direction.z < distance * threshold) continue;
                var point = origin.add(x, 0, z);
                var ground = caster.level().clip(new ClipContext(point.add(0, .65, 0), point.add(0, -1.5, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                if (ground.getType() != HitResult.Type.BLOCK || ground.getDirection() != Direction.UP) continue;
                var top = ground.getLocation().add(0, .012, 0);
                if (caster.level().clip(new ClipContext(eyes, top, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, caster)).getType() != HitResult.Type.MISS) continue;
                int color = distance <= radius * fraction ? 0xB0FF2820 : 0x48FF2820;
                tiles.add(new Tile(column * size, (float)(top.y - origin.y), row * size, color));
            }
        }
        return new GroundWarning(List.copyOf(tiles), size);
    }

    public void submit(PoseStack poses, SubmitNodeCollector collector) {
        if (tiles.isEmpty()) return;
        collector.submitCustomGeometry(poses, RenderTypes.debugFilledBox(), (pose, vertices) -> {
            for (var tile : tiles) {
                vertices.addVertex(pose.pose(), tile.x, tile.y, tile.z).setColor(tile.color);
                vertices.addVertex(pose.pose(), tile.x, tile.y, tile.z + size).setColor(tile.color);
                vertices.addVertex(pose.pose(), tile.x + size, tile.y, tile.z + size).setColor(tile.color);
                vertices.addVertex(pose.pose(), tile.x + size, tile.y, tile.z).setColor(tile.color);
            }
        });
    }
}
