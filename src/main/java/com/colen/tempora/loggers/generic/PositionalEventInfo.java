package com.colen.tempora.loggers.generic;

import com.colen.tempora.loggers.generic.column.Column;

/** Event at a place, logged by a {@link GenericPositionalLogger} */
public abstract class PositionalEventInfo extends GenericEventInfo {

    @Column
    public int dimensionID;

    @Column
    public double x;

    @Column
    public double y;

    @Column
    public double z;

}
