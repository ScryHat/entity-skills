package com.scryhat.entityskills.test;

import com.scryhat.entityskills.CastState;
import com.scryhat.entityskills.EntitySkills;
import com.scryhat.entityskills.Warning;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.entity.SpellProjectile;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.delivery.SpellDelivery;
import net.spell_engine.internals.target.SpellTarget;

public final class Scenarios {
    private static final Identifier FIREBALL = Identifier.parse("wizards:fireball");
    private static final Identifier SWEEP = Identifier.parse("scryhat_entity_skills_test:sweep");
    private static final Identifier DISK = Identifier.parse("scryhat_entity_skills_test:disk");
    private static final Identifier CONE = Identifier.parse("scryhat_entity_skills_test:cone");

    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, Vec3 pos) {
        var mob = type.create(h.getLevel(), EntitySpawnReason.COMMAND);
        mob.snapTo(pos, 0, 0);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.setNoGravity(true);
        if (type == EntityTypes.ZOMBIE) mob.setItemSlot(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultInstance());
        h.assertTrue(h.getLevel().addFreshEntity(mob), "spawn " + type);
        return mob;
    }

    private static Vec3 origin(GameTestHelper h) {
        return h.absoluteVec(new Vec3(1.5, 12, 1.5));
    }

    public static void fireball(GameTestHelper h) {
        var level = h.getLevel();
        var stock = SpellRegistry.from(level).get(FIREBALL).orElseThrow();
        var center = h.absolutePos(BlockPos.ZERO);
        var startLine = Vec3.atCenterOf(ChunkPos.containing(center).getMiddleBlockPosition(center.getY() + 12))
                .add(0, 0, -4);
        record Lane(int power, float range, float loss) {}
        int index = -2;
        for (var lane : List.of(new Lane(0,64,.8f), new Lane(5,12,4), new Lane(10,3,0),
                new Lane(10,20,8), new Lane(0,64,.8f))) {
            var caster = spawn(h, EntityTypes.ZOMBIE, startLine.add(3 * index++, 0, 0));
            var victim = spawn(h, EntityTypes.IRON_GOLEM, caster.position().add(0, 0, 8));
            h.assertTrue(!EntitySkills.cast(caster, FIREBALL, victim, 1, 2), "out-of-range aim accepted");
            if (lane.range == 3) victim.setPos(caster.position().add(0,0,2));
            h.assertTrue(EntitySkills.cast(caster, FIREBALL, victim, lane.power, lane.range), "release " + lane);
            if (lane.range == 3) victim.setPos(caster.position().add(0,0,8));
            var shots = level.getEntitiesOfClass(SpellProjectile.class, caster.getBoundingBox().inflate(3),
                    shot -> shot.getOwner() == caster);
            h.assertTrue(shots.size() == 1, "missing or duplicated projectile");
            var shot = shots.getFirst();
            var start = shot.position();
            h.assertTrue(shot.getSpellEntry().value() == stock.value() && shot.range == lane.range, "wrong spell or range");
            h.runAfterDelay(2, () -> h.assertTrue(shot.getZ() - start.z > .8, "wrong trajectory " + lane + shot.position()));
            h.runAfterDelay(8, () -> {
                float damage = 100 - victim.getHealth();
                boolean crit = lane.power == 0 && Math.abs(damage - 1.2) < .001;
                h.assertTrue(shot.isRemoved() && (crit || Math.abs(damage - lane.loss) < .001), lane + " loss " + damage);
                h.assertTrue((victim.getLastHurtByMob() == caster) == (lane.loss > 0), "wrong attacker");
                h.assertTrue(victim.isOnFire() == (lane.loss > 0), "wrong ignition");
                victim.discard();
                caster.discard();
            });
        }
        h.runAfterDelay(9, () -> {
            var after = SpellRegistry.from(level).get(FIREBALL).orElseThrow().value();
            h.assertTrue(after == stock.value() && after.range == 64
                    && after.impacts.getFirst().action.damage.spell_power_coefficient == .8f, "stock spell changed");
            h.succeed();
        });
    }

    @SuppressWarnings("removal")
    public static void sweep(GameTestHelper h) {
        var level = h.getLevel();
        var board = level.getScoreboard();
        var allies = board.addPlayerTeam("sweep_allies");
        var enemies = board.addPlayerTeam("sweep_enemies");
        var player = (ServerPlayer)h.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(origin(h));
        var mob = spawn(h, EntityTypes.ZOMBIE, origin(h).add(0, 7, 0));
        for (var caster : List.<LivingEntity>of(player, mob)) {
            caster.setYRot(0);
            caster.setItemSlot(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultInstance());
            board.addPlayerToTeam(caster.getScoreboardName(), allies);
            var victims = new ArrayList<Mob>();
            for (int yaw : List.of(-79, 79, 81, 180, 0, 45, -45)) {
                var pos = caster.position().add(Vec3.directionFromRotation(0, yaw).scale(yaw == -45 ? 5 : 2.4));
                var victim = spawn(h, EntityTypes.CREEPER, pos);
                board.addPlayerToTeam(victim.getScoreboardName(), yaw == 45 ? allies : enemies);
                victims.add(victim);
            }
            var wall = BlockPos.containing(caster.position().add(0, 1, 1));
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var commits = new AtomicInteger();
            var considered = new AtomicInteger();
            long start = level.getGameTime();
            if (caster == player) {
                h.assertTrue(!EntitySkills.sweep(player, SWEEP, () -> false, v -> true), "failed gate");
                h.assertTrue(EntitySkills.sweep(player, SWEEP, () -> {
                    h.assertTrue(!EntitySkills.sweep(player, SWEEP, () -> true, v -> true), "recursive commit");
                    return commits.incrementAndGet() == 1;
                }, v -> {
                    h.assertTrue(level.getGameTime() - start == 5, "wrong strike tick");
                    if (v == victims.getFirst()) considered.incrementAndGet();
                    return true;
                }), "player");
            } else {
                var entry = SpellRegistry.from(level).get(SWEEP).orElseThrow();
                h.assertTrue(SpellDelivery.resolveAndDeliver(level, caster, entry, SpellTarget.SearchResult.empty(),
                        new SpellExecution.ImpactContext(), null), "native CUSTOM");
            }
            h.assertTrue(!EntitySkills.sweep(caster, SWEEP, () -> true, v -> true), "double commit");
            caster.setYRot(180);
            caster.setItemSlot(EquipmentSlot.MAINHAND, Items.STICK.getDefaultInstance());
            h.runAfterDelay(4, () -> h.assertTrue(victims.stream().allMatch(v -> v.getHealth() == 20), "early hit"));
            h.runAfterDelay(6, () -> {
                for (int i = 0; i < victims.size(); i++) {
                    var v = victims.get(i);
                    double expected = i < 2 ? (caster == player ? 7.8 : 10.4) : 0;
                    h.assertTrue(Math.abs(20 - v.getHealth() - expected) < .001, caster + " lane " + i + ": " + v.getHealth());
                    if (i < 2) h.assertTrue(v.getLastHurtByMob() == caster, "melee attribution");
                    v.discard();
                }
                if (caster == player) h.assertTrue(commits.get() == 1 && considered.get() == 1, "cost or hit count");
                level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            });
        }
        h.runAfterDelay(7, () -> {
            board.removePlayerTeam(allies);
            board.removePlayerTeam(enemies);
            mob.discard();
            h.succeed();
        });
    }

    public static void areas(GameTestHelper h) {
        for (var spell : List.of(CONE, DISK, SWEEP)) {
            var pos = origin(h).add(0, spell == DISK ? 8 : spell == SWEEP ? 16 : 0, 0);
            var caster = spawn(h, EntityTypes.ZOMBIE, pos);
            var front = spawn(h, EntityTypes.CREEPER, pos.add(0,0,2));
            var side = spawn(h, EntityTypes.CREEPER, pos.add(2,0,0));
            var excluded = spawn(h, EntityTypes.CREEPER, pos.add(1,0,3));
            if (spell == SWEEP) {
                h.assertTrue(EntitySkills.windup(caster, spell) == 5 && EntitySkills.recovery(caster, spell) == 5, "timing");
                h.assertTrue(EntitySkills.cast(caster, SWEEP, front, 5, 3), "sweep start");
                EntitySkills.clear(caster);
                h.runAfterDelay(6, () -> {
                    h.assertTrue(front.getHealth() == 20, "interrupted sweep hit");
                    h.assertTrue(EntitySkills.cast(caster, SWEEP, front, 5, 4, v -> v == front), "restart sweep");
                });
            } else {
                int ticks = EntitySkills.duration(caster, spell);
                h.assertTrue(ticks == 10 && EntitySkills.warn(caster, spell, ticks, 0), "start warning");
                var state = CastState.of(caster);
                var warning = state.entitySkills$warning();
                h.assertTrue(warning.arc() == (spell == CONE ? 90 : 360) && warning.radius() == 4
                        && warning.start() == h.getLevel().getGameTime(), "geometry mismatch");
                h.runAfterDelay(10, () -> {
                    h.assertTrue(EntitySkills.cast(caster, spell, front, 4, 0, v -> v != excluded), "area release");
                    h.assertTrue(state.entitySkills$warning() == Warning.NONE, "stale marker");
                    h.assertTrue(EntitySkills.warn(caster, spell, ticks, 5), "restart");
                    EntitySkills.clear(caster);
                    h.assertTrue(state.entitySkills$warning() == Warning.NONE, "interrupt");
                });
            }
            h.runAfterDelay(12, () -> {
                h.assertTrue(front.getHealth() == (spell == SWEEP ? 13.5f : 16)
                        && side.getHealth() == (spell == DISK ? 16 : 20) && excluded.getHealth() == 20,
                        spell + " front/side/excluded " + front.getHealth() + "/" + side.getHealth() + "/" + excluded.getHealth());
                for (var mob : List.of(caster, front, side, excluded)) mob.discard();
            });
        }
        h.runAfterDelay(13, h::succeed);
    }
}
