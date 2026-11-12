package com.colen.tempora.loggers.entity_death;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.MobNames;
import com.colen.tempora.utils.PlayerUtils;

public class EntityDeathEventInfo extends PositionalEventInfo {

    @Column(nameRole = MobNames.class)
    public String entityName = "";

    // See DeathCause
    @Column(nameRole = MobNames.class, group = "killer")
    public String killerMob = "";

    @Column
    public String damageType = "";

    // See DeathCause
    @Column(type = ColumnType.PLAYER)
    public String killerPlayerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    @Column
    public String entityUUID = "";

    @Column
    public float rotationYaw;

    @Column
    public float rotationPitch;

    @Override
    public String getLoggerName() {
        return TemporaEvents.ENTITY_DEATH;
    }
}
