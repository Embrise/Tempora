package com.colen.tempora.loggers.player_position;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.utils.PlayerUtils;

public class PlayerPositionEventInfo extends PositionalEventInfo {

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    @Override
    public String getLoggerName() {
        return TemporaEvents.PLAYER_POSITION;
    }

}
