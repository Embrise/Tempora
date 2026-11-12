package com.colen.tempora;

import static com.colen.tempora.utils.GenericUtils.shouldTemporaRun;

import net.minecraftforge.common.MinecraftForge;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.colen.tempora.config.Config;
import com.colen.tempora.events.ServerTickHandler;
import com.colen.tempora.loggers.generic.GenericLogger;
import com.colen.tempora.regions.TemporaRegionRegistry;
import com.colen.tempora.utils.WorldGenTicks;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppingEvent;

/** Server-side collection only. Clients need no Tempora jar or protocol. */
@Mod(
    modid = Tempora.MODID,
    version = Tags.VERSION,
    name = Tempora.MODNAME,
    acceptedMinecraftVersions = "[1.7.10]",
    acceptableRemoteVersions = "*",
    dependencies = "required-after:gtnhlib@[0.11.52,);after:appliedenergistics2;after:NotEnoughItems")
public class Tempora {

    public static final String MODID = "tempora";
    public static final String MODNAME = "Tempora";
    public static final Logger LOG = LogManager.getLogger(MODID);

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Config.load(event.getModConfigurationDirectory());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        TemporaEvents.registerAll();
        TemporaLoggerManager.loadConfig();
        MinecraftForge.EVENT_BUS.register(new WorldGenTicks.ChunkSaves());
        FMLCommonHandler.instance()
            .bus()
            .register(new ServerTickHandler());
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        if (!shouldTemporaRun()) {
            LOG.info("Tempora is disabled in config/tempora/tempora.cfg, so nothing will be logged.");
            return;
        }
        TemporaRegionRegistry.load();
        for (GenericLogger<?> logger : TemporaLoggerManager.getLoggerList()) logger.registerEvent();
        GenericLogger.onServerStart();
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        GenericLogger.onServerClose();
        TemporaRegionRegistry.unload();
    }
}
