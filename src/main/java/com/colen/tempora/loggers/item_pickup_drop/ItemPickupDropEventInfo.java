package com.colen.tempora.loggers.item_pickup_drop;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.ItemNames;
import com.colen.tempora.utils.PlayerUtils;
import com.colen.tempora.utils.nbt.NBTUtils;

public class ItemPickupDropEventInfo extends PositionalEventInfo {

    // An ItemPickupDropLogger.Action
    @Column
    public int action;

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

    // Which way the player was looking in degrees like MC stores it, a thrown item heads off this way
    @Column
    public float rotationYaw;

    @Column
    public float rotationPitch;

    @Override
    public String getLoggerName() {
        return TemporaEvents.ITEM_PICKUP_DROP;
    }
}
