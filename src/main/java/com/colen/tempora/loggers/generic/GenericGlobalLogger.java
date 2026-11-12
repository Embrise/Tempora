package com.colen.tempora.loggers.generic;

/** Logger for server-wide events without coordinates. Region rules do not apply. */
@SuppressWarnings("SqlDialectInspection")
public abstract class GenericGlobalLogger<EventInfo extends GlobalEventInfo> extends GenericLogger<EventInfo> {

    /**
     * Fills in the shared bits (id and time) and queues it. Every log method builds its event through this, whether
     * Forge triggered it or another mod reported it
     */
    protected final void logEvent(EventInfo eventInfo) {
        logNewEvent(eventInfo);
    }

}
