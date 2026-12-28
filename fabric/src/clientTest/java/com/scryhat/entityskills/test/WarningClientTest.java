package com.scryhat.entityskills.test;

import com.scryhat.entityskills.CastState;
import com.scryhat.entityskills.EntitySkills;
import com.scryhat.entityskills.Warning;
import com.scryhat.entityskills.client.GroundWarning;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class WarningClientTest implements FabricClientGameTest {
    @Override public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            var connection = world.getConnection();
            var caster = server.computeOnServer(instance -> {
                var level = connection.getServerLevel();
                var pos = connection.getServerPlayer().blockPosition().above(15);
                for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                    level.setBlockAndUpdate(pos.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
                level.setBlockAndUpdate(pos.offset(0, 0, 2), Blocks.STONE_SLAB.defaultBlockState());
                var mob = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
                mob.setInvulnerable(true);
                mob.setNoAi(true);
                mob.snapTo(Vec3.atBottomCenterOf(pos), 0, 0);
                if (!level.addFreshEntity(mob)) throw new AssertionError("spawn");
                return mob;
            });
            int id = caster.getId();
            var p = caster.position();
            server.runCommand("gamemode spectator @a");
            server.runCommand("tp @a " + p.x + " " + (p.y + 6) + " " + (p.z + 7) + " 180 40");
            context.waitFor(client -> client.level.getEntity(id) instanceof CastState);
            context.waitTicks(12);
            for (String name : List.of("cone", "disk")) {
                var snapshot = server.computeOnServer(instance -> {
                    if (!EntitySkills.warn(caster, Identifier.parse("scryhat_entity_skills_test:" + name), 80, 0))
                        throw new AssertionError("warning refused");
                    return CastState.of(caster).entitySkills$warning();
                });
                context.waitFor(client -> ((CastState)client.level.getEntity(id)).entitySkills$warning().equals(snapshot));
                context.waitTicks(8);
                context.runOnClient(client -> {
                    var state = client.getEntityRenderDispatcher().extractEntity(client.level.getEntity(id), 0);
                    var tiles = ((GroundWarning.State)state).entitySkills$mesh().tiles();
                    boolean behind = tiles.stream().anyMatch(t -> t.z() < 0);
                    if (behind != name.equals("disk") || tiles.stream().noneMatch(t -> t.y() > .45f)
                            || tiles.stream().map(GroundWarning.Tile::color).distinct().count() != 2)
                        throw new AssertionError("bad " + name + " mesh: " + tiles.size());
                    System.out.println("Synced " + name + ": " + tiles.size() + " terrain tiles");
                });
                server.runOnServer(instance -> EntitySkills.clear(caster));
                context.waitFor(client -> ((CastState)client.level.getEntity(id)).entitySkills$warning() == Warning.NONE);
                server.runOnServer(instance -> {
                    if (instance.overworld().getGameTime() >= snapshot.start() + snapshot.ticks())
                        throw new AssertionError("clear was not received before expiry");
                });
            }
            server.runCommand("tp @a " + p.x + " " + p.y + " " + (p.z + 3));
            server.runCommand("gamemode survival @a");
            server.runOnServer(instance -> {
                var player = connection.getServerPlayer();
                caster.setTarget(player);
                var before = player.getHealth();
                var disk = Identifier.parse("scryhat_entity_skills_test:disk");
                if (!EntitySkills.cast(caster, disk, player, 4, 0) || !(player.getHealth() < before)
                        || player.getLastHurtByMob() != caster) throw new AssertionError("hostile player missed");
                System.out.println("Hostile player damage: " + (before - player.getHealth()));
            });
        }
    }
}
