package com.colen.tempora.loggers.achievement;

import net.minecraft.stats.Achievement;
import net.minecraft.stats.StatBase;
import net.minecraft.stats.StatList;

import org.jetbrains.annotations.Nullable;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.AchievementNames;
import com.colen.tempora.utils.PlayerUtils;

// Player earning an achievement, at where they stood
public class AchievementEventInfo extends PositionalEventInfo {

    @Column(type = ColumnType.PLAYER)
    public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

    // Achievement stat ID, e.g. achievement.mineWood
    @Column(nameRole = AchievementNames.class)
    public String achievementID = "";

    // The achievement, or null if no mod adds it any more
    public @Nullable Achievement achievement() {
        StatBase stat = StatList.func_151177_a(achievementID);
        return stat instanceof Achievement achievement ? achievement : null;
    }

    @Override
    public String getLoggerName() {
        return TemporaEvents.ACHIEVEMENT;
    }
}
