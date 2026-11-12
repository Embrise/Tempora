package com.colen.tempora.loggers.entity_position;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;

public class EntityPositionEventInfo extends PositionalEventInfo {

    // Mob's number in this logger's Mobs table, which holds its UUID and name once however often it's logged. Set by
    // the logger as the event is stored
    @Column
    public long mobID;

    // Not columns, they live in the Mobs table. Set when the mob is logged and filled in again when events are read
    // back
    public String entityName = "";
    public String entityUUID = "";

    @Column
    public float rotationYaw;

    @Column
    public float rotationPitch;

    @Override
    public String getLoggerName() {
        return TemporaEvents.ENTITY_POSITION;
    }
}
