package com.colen.tempora.events;

import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.GenericLogger;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public class ServerTickHandler {

    private static volatile boolean savingPaused;

    public static boolean isSavingPaused() {
        return savingPaused;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        // ServerUtilities pauses saving while copying the world. Only inspect the world on the server thread.
        WorldServer overworld = DimensionManager.getWorld(0);
        savingPaused = overworld != null && overworld.levelSaving;

        TemporaEvents.blockChangeLogger.onTickEnd();
        GenericLogger.announceFailures();
    }
}
