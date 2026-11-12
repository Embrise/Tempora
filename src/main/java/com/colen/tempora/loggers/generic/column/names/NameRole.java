package com.colen.tempora.loggers.generic.column.names;

import java.util.List;

/** Groups related database columns (for example item ID and metadata) for validation and indexing. */
public interface NameRole {

    List<NamePart> parts();
}
