package com.colen.tempora.loggers.weather;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.GlobalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;

public class WeatherEventInfo extends GlobalEventInfo {

    // Weather is per dimension, though most follow the overworld
    @Column
    public int dimensionID;

    // CLEAR, RAIN or THUNDER
    @Column
    public String weather = "";

    @Column
    public String previousWeather = "";

    @Override
    public String getLoggerName() {
        return TemporaEvents.WEATHER;
    }
}
