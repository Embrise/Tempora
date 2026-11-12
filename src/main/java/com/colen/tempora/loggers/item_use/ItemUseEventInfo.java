package com.colen.tempora.loggers.item_use;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.ItemNames;
import com.colen.tempora.utils.PlayerUtils;

public class ItemUseEventInfo extends PositionalEventInfo {

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    @Column(nameRole = ItemNames.class, part = ItemNames.ID)
    public int itemID;

    @Column(nameRole = ItemNames.class, part = ItemNames.META)
    public int itemMetadata;

    @Override
    public String getLoggerName() {
        return TemporaEvents.ITEM_USE;
    }
}
