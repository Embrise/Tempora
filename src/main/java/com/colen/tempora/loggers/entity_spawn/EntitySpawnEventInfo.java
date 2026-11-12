package com.colen.tempora.loggers.entity_spawn;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.names.lookups.MobNames;

public class EntitySpawnEventInfo extends PositionalEventInfo {

    @Column(nameRole = MobNames.class)
    public String entityName = "";

    @Column
    public String entityUUID = "";

    @Column
    public float rotationYaw;

    @Column
    public float rotationPitch;

    @Override
    public String getLoggerName() {
        return TemporaEvents.ENTITY_SPAWN;
    }
}
