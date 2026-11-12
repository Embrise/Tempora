package com.colen.tempora.loggers.player_connection;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.GlobalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.utils.PlayerUtils;

// Player joining or leaving and where they were at the time
public class PlayerConnectionEventInfo extends GlobalEventInfo {

    // A PlayerConnectionLogger.Action
    @Column
    public int action;

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    // Why a player left, a translation key like disconnect.timeout or the kick message text. Empty for joins
    @Column
    public String reason = "";

    @Column
    public int dimensionID;

    @Column
    public double x;

    @Column
    public double y;

    @Column
    public double z;

    @Override
    public String getLoggerName() {
        return TemporaEvents.PLAYER_CONNECTION;
    }
}
