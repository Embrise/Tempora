package com.colen.tempora.loggers.command;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.utils.PlayerUtils;

public class CommandEventInfo extends PositionalEventInfo {

    // Commands longer than this get cut short in chat
    private static final int MAX_SHOWN_LENGTH = 40;

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    @Column
    public String commandName = "";

    @Column
    public String arguments = "";

    @Override
    public String getLoggerName() {
        return TemporaEvents.COMMAND;
    }
}
