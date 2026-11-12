package com.colen.tempora.loggers.generic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import net.minecraftforge.common.config.Configuration;

import com.colen.tempora.regions.LogRule;
import com.colen.tempora.regions.TemporaRegionRegistry;
import com.colen.tempora.regions.TemporaWorldRegion;

/** Logger for events with dimension and coordinates. Saved region rules control collection. */
@SuppressWarnings("SqlDialectInspection")
public abstract class GenericPositionalLogger<EventInfo extends PositionalEventInfo> extends GenericLogger<EventInfo> {

    private boolean logByDefault;

    // Default for the logByDefault config. Override to false for loggers that make too much data to run everywhere, so
    // they only log inside regions that turn them on
    protected boolean defaultForLogByDefault() {
        return true;
    }

    // Whether this logs where no region has a rule for it
    public boolean logsByDefault() {
        return logByDefault;
    }

    // Smallest region here with a rule for this logger decides, otherwise logByDefault does. Full rules in
    // TemporaRegionRegistry
    public final boolean canLogHere(double x, double y, double z, int dimID) {
        TemporaWorldRegion region = TemporaRegionRegistry.findDecidingRegion(getLoggerName(), dimID, x, y, z);
        if (region == null) return logByDefault;

        return region.getRule(getLoggerName()) == LogRule.ON;
    }

    /**
     * Fills in the shared bits (id, time and place) and queues it. Every log method builds its event through this,
     * whether Forge triggered it or another mod reported it through {@link com.colen.tempora.api.TemporaApi}
     */
    protected final void logEvent(EventInfo eventInfo, int dimensionID, double x, double y, double z) {
        eventInfo.dimensionID = dimensionID;
        eventInfo.x = x;
        eventInfo.y = y;
        eventInfo.z = z;

        // A position that isn't a number (some mod's broken entity) can't be stored or found by place. Turned away here
        // since in a batch it'd make the events around it retry one at a time
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            if (!isActive()) return;
            eventInfo.timestamp = System.currentTimeMillis();
            noteDroppedEvent(eventInfo, "its position is not a number");
            return;
        }

        logNewEvent(eventInfo);
    }

    @Override
    final boolean shouldRecord(EventInfo eventInfo) {
        return canLogHere(eventInfo.x, eventInfo.y, eventInfo.z, eventInfo.dimensionID);
    }

    @Override
    final void kindConfig(Configuration config) {
        logByDefault = config.getBoolean(
            "logByDefault",
            getLoggerName(),
            defaultForLogByDefault(),
            "Whether this logger records events in places where no region has a rule for it. Existing saved region rules can turn it ON or OFF inside specific regions.");
    }

    @Override
    final Map<String, String> tableIndexes() {
        Map<String, String> indexes = super.tableIndexes();
        // The f: columns on the end so f: gets checked in the index. Otherwise every event in range gets read from the
        // table just to look at them, 8M rows within r:64 went from ~1s to past the 10s time limit
        List<String> columns = new ArrayList<>(Arrays.asList("dimensionID", "x", "y", "z", "timestamp"));
        columns.addAll(nameColumns().indexColumns());
        indexes.put("xyz_dimension_time", String.join(", ", columns));
        return indexes;
    }

}
