package com.colen.tempora.loggers.generic.column.names.lookups;

import java.util.Collections;
import java.util.List;

import com.colen.tempora.loggers.generic.column.names.NamePart;
import com.colen.tempora.loggers.generic.column.names.NameRole;

/** Achievements by stat ID (e.g. "achievement.mineWood"), on a String field */
public final class AchievementNames implements NameRole {

    public static final String ID = "id";

    private static final List<NamePart> PARTS = Collections.singletonList(NamePart.text(ID));

    @Override
    public List<NamePart> parts() {
        return PARTS;
    }

}
