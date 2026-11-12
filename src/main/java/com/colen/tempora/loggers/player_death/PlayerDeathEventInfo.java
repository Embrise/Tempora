package com.colen.tempora.loggers.player_death;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.MobNames;
import com.colen.tempora.utils.PlayerUtils;

public class PlayerDeathEventInfo extends PositionalEventInfo {

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    // See DeathCause
    @Column(type = ColumnType.PLAYER)
    public String killerPlayerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    // See DeathCause
    @Column(nameRole = MobNames.class)
    public String killerMob = "";

    @Column
    public String damageType = "";

    @Column
    public int xpLevel;

    // keepInventory gamerule, decides whether they dropped everything
    @Column
    public boolean keepInventory;

    @Column
    public float rotationYaw;

    @Column
    public float rotationPitch;

    @Override
    public String getLoggerName() {
        return TemporaEvents.PLAYER_DEATH;
    }
}
