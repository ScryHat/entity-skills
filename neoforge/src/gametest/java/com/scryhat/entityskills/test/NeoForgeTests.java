package com.scryhat.entityskills.test;

import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("scryhat_entity_skills_test")
public class NeoForgeTests {
    public NeoForgeTests(IEventBus bus) {
        DeferredRegister<Consumer<GameTestHelper>> tests =
                DeferredRegister.create(Registries.TEST_FUNCTION, "scryhat_entity_skills_test");
        tests.register("fireball", () -> Scenarios::fireball);
        tests.register("sweep", () -> Scenarios::sweep);
        tests.register("areas", () -> Scenarios::areas);
        tests.register(bus);
    }
}
