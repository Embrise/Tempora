package com.colen.tempora.loggers.generic.column.names.lookups;

import java.util.Arrays;
import java.util.List;

import com.colen.tempora.loggers.generic.column.names.NamePart;
import com.colen.tempora.loggers.generic.column.names.NameRole;

/**
 * Items by {@code Item.getIdFromItem} and damage, on two int fields. For a block store its pick block, the item you get
 * middle clicking it, and not the block itself, f: goes by the names players see and those are item names. Blocks with
 * no item are named by their block ID with any meta
 */
public final class ItemNames implements NameRole {

    public static final String ID = "id";
    public static final String META = "meta";

    private static final List<NamePart> PARTS = Arrays.asList(NamePart.integer(ID), NamePart.integer(META));

    @Override
    public List<NamePart> parts() {
        return PARTS;
    }

}
