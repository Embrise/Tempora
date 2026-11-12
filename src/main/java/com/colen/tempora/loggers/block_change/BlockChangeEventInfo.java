package com.colen.tempora.loggers.block_change;

import org.jetbrains.annotations.Nullable;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.ItemNames;
import com.colen.tempora.utils.PlayerUtils;
import com.colen.tempora.utils.nbt.NBTUtils;

public class BlockChangeEventInfo extends PositionalEventInfo {

    @Column
    public int beforeBlockID;

    @Column
    public int beforeMetadata;

    @Column(nameRole = ItemNames.class, part = ItemNames.ID, group = "before")
    public int beforePickBlockID;

    @Column(nameRole = ItemNames.class, part = ItemNames.META, group = "before")
    public int beforePickBlockMeta;

    @Column(type = ColumnType.NBT)
    public String beforeEncodedNBT = NBTUtils.NO_NBT;

    @Column
    public int afterBlockID;

    @Column
    public int afterMetadata;

    @Column(nameRole = ItemNames.class, part = ItemNames.ID, group = "after")
    public int afterPickBlockID;

    @Column(nameRole = ItemNames.class, part = ItemNames.META, group = "after")
    public int afterPickBlockMeta;

    @Column(type = ColumnType.NBT)
    public String afterEncodedNBT = NBTUtils.NO_NBT;

    // Trace's number in the trace table, set as the event is written (see BlockChangeLogger.writeExtras), 0 if none.
    // Not sent to the client
    @Column
    public long stackTraceID;

    // Trace hash (StackTraceUtils.getID) that writeExtras uses to find its number. Not stored
    public long stackTraceHash;

    @Column(type = ColumnType.PLAYER)
    public String closestPlayerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    // Whole blocks, a whole number takes a few bytes where any other double takes eight
    @Column
    public double closestPlayerDistance;

    private String stackTrace;

    // Trace that changed the block, read from the trace table along with the event
    void setStackTrace(String stackTrace) {
        this.stackTrace = stackTrace;
    }

    // Trace that changed the block once read back, null if it isn't stored
    public @Nullable String getStackTrace() {
        return stackTrace;
    }

    @Override
    public String getLoggerName() {
        return TemporaEvents.BLOCK_CHANGE;
    }
}
