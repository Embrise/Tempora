package com.colen.tempora.loggers.tps;

import java.util.concurrent.TimeUnit;

import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.config.Configuration;

import org.jetbrains.annotations.NotNull;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.enums.LoggerEventType;
import com.colen.tempora.loggers.generic.GenericGlobalLogger;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

// Count ticks over elapsed time so a long freeze shows up even when the mean tick duration stays below 50 ms.
public class TPSLogger extends GenericGlobalLogger<TPSEventInfo> {

    @Override
    protected boolean defaultForEnabled() {
        return false;
    }

    private static final double NANOS_PER_MILLI = 1_000_000;
    private static final double NANOS_PER_SECOND = 1_000_000_000;
    // Singleplayer going this long between ticks was paused
    private static final long PAUSE_NANOS = 1_000_000_000;

    private int loggingIntervalSeconds;

    // Interval being counted, server thread only
    private boolean counting;
    private long intervalStartNanos;
    private long lastTickEndNanos;
    private int lastTickCounter;
    private int ticks;
    private long totalTickNanos;
    private long maxTickNanos;

    @Override
    public @NotNull String getLoggerName() {
        return TemporaEvents.TPS;
    }

    @Override
    public @NotNull String getShortName() {
        return "tps";
    }

    @Override
    public @NotNull TPSEventInfo newEventInfo() {
        return new TPSEventInfo();
    }

    @Override
    public @NotNull LoggerEventType getLoggerEventType() {
        return LoggerEventType.MinecraftEvent;
    }

    @Override
    public void handleCustomLoggerConfig(Configuration config) {
        loggingIntervalSeconds = config.getInt(
            "loggingIntervalSeconds",
            getLoggerName(),
            60,
            1,
            86_400,
            "How often the server's TPS is recorded, in seconds of real time. Each record covers every tick since the last one.");
    }

    @SubscribeEvent
    @SuppressWarnings("unused")
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!isEnabledByConfig) return;
        if (event.phase != TickEvent.Phase.END) return;

        MinecraftServer server = MinecraftServer.getServer();
        int tickCounter = server.getTickCounter();
        long now = System.nanoTime();
        // How long this tick took, the server records it just before this fires
        long tickNanos = server.tickTimeArray[tickCounter % server.tickTimeArray.length];
        long tickStart = now - tickNanos;

        // Tick counter starts at 0 per server, so a singleplayer world opened after another starts fresh instead of
        // mixing in the old world's ticks
        if (!counting || tickCounter < lastTickCounter) {
            counting = true;
            startInterval(tickStart);
        } else if (!server.isDedicatedServer() && tickStart - lastTickEndNanos > PAUSE_NANOS) {
            // A paused world doesn't tick, leave that time out or it looks like lag
            intervalStartNanos += tickStart - lastTickEndNanos;
        }
        lastTickCounter = tickCounter;
        lastTickEndNanos = now;

        ticks++;
        totalTickNanos += tickNanos;
        maxTickNanos = Math.max(maxTickNanos, tickNanos);

        long elapsedNanos = now - intervalStartNanos;
        if (elapsedNanos < TimeUnit.SECONDS.toNanos(loggingIntervalSeconds)) return;

        logTickTimes(ticks, elapsedNanos, totalTickNanos, maxTickNanos);
        startInterval(now);
    }

    private void startInterval(long startNanos) {
        intervalStartNanos = startNanos;
        ticks = 0;
        totalTickNanos = 0;
        maxTickNanos = 0;
    }

    // Existing integrations without an elapsed time still get the old estimate.
    public void logTickTimes(int ticks, long totalTickNanos, long maxTickNanos) {
        logTickTimes(ticks, Math.max(1L, totalTickNanos), totalTickNanos, maxTickNanos);
    }

    // Elapsed time includes periods when the server could not run ticks.
    public void logTickTimes(int ticks, long elapsedNanos, long totalTickNanos, long maxTickNanos) {
        if (!isEnabledByConfig || ticks <= 0 || elapsedNanos <= 0) return;

        TPSEventInfo eventInfo = new TPSEventInfo();
        eventInfo.meanTickMs = totalTickNanos / NANOS_PER_MILLI / ticks;
        eventInfo.maxTickMs = maxTickNanos / NANOS_PER_MILLI;
        // Over 20 when ticks held up in the last interval were caught up on in this one
        eventInfo.tps = Math.min(20, ticks * NANOS_PER_SECOND / elapsedNanos);

        logEvent(eventInfo);
    }
}
