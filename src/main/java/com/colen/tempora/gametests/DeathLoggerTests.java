package com.colen.tempora.gametests;

import static com.colen.tempora.gametests.PositionalLoggerTests.assertCount;
import static com.colen.tempora.gametests.PositionalLoggerTests.eventsAtPlayer;
import static com.colen.tempora.gametests.PositionalLoggerTests.uuid;
import static com.colen.tempora.gametests.TestSupport.assertWellFormed;
import static com.colen.tempora.gametests.TestSupport.fakePlayer;
import static com.gtnewhorizons.horizonqa.api.TestPos.at;

import java.util.List;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

import com.colen.tempora.Tempora;
import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.player_death.PlayerDeathEventInfo;
import com.colen.tempora.utils.PlayerUtils;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

import cpw.mods.fml.common.eventhandler.EventBus;

// Player deaths go to the player death logger and mob deaths to the mob one, each with what killed them
@GameTestHolder(Tempora.MODID)
public class DeathLoggerTests {

    private static final int WRITE_TICKS = 100;
    private static final int TIMEOUT_TICKS = 200;

    private static final TestPos BLOCK = at(2, 1, 2);

    @GameTest(timeoutTicks = TIMEOUT_TICKS)
    public static void playerDeathIsLogged(GameTestHelper helper) {
        FakePlayer player = fakePlayer(helper, "player_death");
        Probe<List<PositionalEventInfo>> probe = new Probe<>(helper, "playerDeathIsLogged");
        Probe<List<PositionalEventInfo>> mobDeaths = new Probe<>(helper, "playerDeathIsLogged.mob");
        boolean keepInventory = helper.getWorld()
            .getGameRules()
            .getGameRuleBooleanValue("keepInventory");

        helper.startSequence()
            .thenExecute("a zombie kills a player on level 7", () -> {
                player.experienceLevel = 7;
                EntityZombie zombie = new EntityZombie(helper.getWorld());
                die(helper, player, DamageSource.causeMobDamage(zombie));
            })
            .thenWaitUntil(
                "death is logged",
                WRITE_TICKS,
                () -> assertCount(
                    helper,
                    probe.poll(() -> eventsAtPlayer(helper, TemporaEvents.playerDeathLogger, player)),
                    1))
            .thenExecute("event reads back intact", () -> {
                PlayerDeathEventInfo event = (PlayerDeathEventInfo) probe.latest()
                    .get(0);
                helper.assertEquals(uuid(player), event.playerUUID, "playerUUID");
                helper.assertEquals(PlayerUtils.UNKNOWN_PLAYER_NAME, event.killerPlayerUUID, "killerPlayerUUID");
                helper.assertEquals("Zombie", event.killerMob, "killerMob");
                helper.assertEquals("mob", event.damageType, "damageType");
                helper.assertEquals(7L, event.xpLevel, "xpLevel");
                helper.assertEquals(keepInventory, event.keepInventory, "keepInventory");
                assertWellFormed(helper, TemporaEvents.playerDeathLogger, probe.latest());
            })
            .thenWaitUntil(
                "the mob death logger left it out",
                WRITE_TICKS,
                () -> assertCount(
                    helper,
                    mobDeaths.poll(() -> eventsAtPlayer(helper, TemporaEvents.entityDeathLogger, player)),
                    0))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = TIMEOUT_TICKS)
    public static void playerKillerIsLogged(GameTestHelper helper) {
        FakePlayer victim = fakePlayer(helper, "pvp_victim");
        FakePlayer killer = fakePlayer(helper, "pvp_killer");
        Probe<List<PositionalEventInfo>> probe = new Probe<>(helper, "playerKillerIsLogged");

        helper.startSequence()
            .thenExecute("one player kills another", () -> die(helper, victim, DamageSource.causePlayerDamage(killer)))
            .thenWaitUntil(
                "death is logged",
                WRITE_TICKS,
                () -> assertCount(
                    helper,
                    probe.poll(() -> eventsAtPlayer(helper, TemporaEvents.playerDeathLogger, victim)),
                    1))
            .thenExecute("the killer is stored as a player", () -> {
                PlayerDeathEventInfo event = (PlayerDeathEventInfo) probe.latest()
                    .get(0);
                helper.assertEquals(uuid(victim), event.playerUUID, "playerUUID");
                helper.assertEquals(uuid(killer), event.killerPlayerUUID, "killerPlayerUUID");
                helper.assertEquals("", event.killerMob, "killerMob");
                helper.assertEquals("player", event.damageType, "damageType");
            })
            .thenSucceed();
    }

    // The event a dying entity fires, since fake players can't die and the test server removes animals. Posted on the
    // death loggers' own bus since other mods' handlers act on deaths (graves) or expect a logged in player
    private static void die(GameTestHelper helper, EntityLivingBase entity, DamageSource source) {
        EventBus bus = new EventBus();
        bus.register(TemporaEvents.entityDeathLogger);
        bus.register(TemporaEvents.playerDeathLogger);
        helper.assertFalse(bus.post(new LivingDeathEvent(entity, source)), "the death was cancelled");
    }
}
