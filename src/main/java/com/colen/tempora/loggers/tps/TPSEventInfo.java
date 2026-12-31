package com.colen.tempora.loggers.tps;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.GlobalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;

// Server TPS over one logging interval, ending at the event's timestamp
public class TPSEventInfo extends GlobalEventInfo {

    // Actual ticks per second, capped at 20. Older records estimated TPS from the mean tick duration.
    @Column
    public double tps;

    @Column
    public double meanTickMs;

    // Slowest single tick, shows lag spikes the mean smooths over
    @Column
    public double maxTickMs;

    @Override
    public String getLoggerName() {
        return TemporaEvents.TPS;
    }
}
