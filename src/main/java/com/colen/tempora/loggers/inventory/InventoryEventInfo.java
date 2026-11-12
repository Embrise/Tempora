package com.colen.tempora.loggers.inventory;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.ItemNames;
import com.colen.tempora.utils.PlayerUtils;
import com.colen.tempora.utils.nbt.NBTUtils;

public class InventoryEventInfo extends PositionalEventInfo {

    @Column
    public String containerName = "";

    @Column
    public int direction;

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    @Column(nameRole = ItemNames.class, part = ItemNames.ID)
    public int itemID;

    @Column(nameRole = ItemNames.class, part = ItemNames.META)
    public int itemMetadata;

    @Column
    public int amount;

    // NBTUtils.NO_NBT if the item had none, NBTUtils.NBT_DISABLED if it had some but logNBT was off
    @Column(type = ColumnType.NBT)
    public String encodedNBT = NBTUtils.NO_NBT;

    @Override
    public String getLoggerName() {
        return TemporaEvents.INVENTORY;
    }
}
