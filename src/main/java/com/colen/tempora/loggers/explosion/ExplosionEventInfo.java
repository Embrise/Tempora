package com.colen.tempora.loggers.explosion;

import static cpw.mods.fml.common.network.ByteBufUtils.readVarInt;
import static cpw.mods.fml.common.network.ByteBufUtils.varIntByteCount;
import static cpw.mods.fml.common.network.ByteBufUtils.writeVarInt;

import org.apache.commons.lang3.Validate;

import com.colen.tempora.TemporaEvents;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.lookups.MobNames;
import com.colen.tempora.utils.PlayerUtils;
import com.google.common.base.Charsets;

import io.netty.buffer.ByteBuf;

public class ExplosionEventInfo extends PositionalEventInfo {

    @Column
    public float power;
    @Column(nameRole = MobNames.class)
    public String exploder = PlayerUtils.UNKNOWN_CAUSE;
    @Column(type = ColumnType.PLAYER)
    public String closestPlayerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;
    @Column
    public double closestPlayerDistance;
    @Column
    public String affectedBlockCoordinates = "";

    // Gets round the string length limit for big affectedBlockCoordinates lists. TODO review this
    public static void writeUTF8String(ByteBuf to, String string) {
        byte[] utf8Bytes = string.getBytes(Charsets.UTF_8);
        // Up to 4 bytes for the length VarInt (~268 MB)
        Validate.isTrue(varIntByteCount(utf8Bytes.length) <= 3, "The string is too long for this encoding.");
        writeVarInt(to, utf8Bytes.length, 3);
        to.writeBytes(utf8Bytes);
    }

    public static String readUTF8String(ByteBuf from) {
        int len = readVarInt(from, 3);
        String str = from.toString(from.readerIndex(), len, Charsets.UTF_8);
        from.readerIndex(from.readerIndex() + len);
        return str;
    }

    @Override
    public String getLoggerName() {
        return TemporaEvents.EXPLOSION;
    }
}
