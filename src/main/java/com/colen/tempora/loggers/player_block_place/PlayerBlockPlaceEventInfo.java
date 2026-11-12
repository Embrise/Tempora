package com.colen.tempora.loggers.player_block_place;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.ItemNames;
import com.colen.tempora.utils.PlayerUtils;
import com.colen.tempora.utils.nbt.NBTUtils;

public class PlayerBlockPlaceEventInfo extends PositionalEventInfo {

    @Column
    public int blockID;

    @Column
    public int metadata;

    @Column(nameRole = ItemNames.class, part = ItemNames.ID)
    public int pickBlockID;

    @Column(nameRole = ItemNames.class, part = ItemNames.META)
    public int pickBlockMeta;

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    @Column(type = ColumnType.NBT)
    public String encodedNBT = NBTUtils.NO_NBT;

    @Override
    public String getLoggerName() {
        return TemporaEvents.PLAYER_BLOCK_PLACE;
    }
}
