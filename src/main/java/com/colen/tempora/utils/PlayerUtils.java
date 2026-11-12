package com.colen.tempora.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import net.minecraftforge.common.UsernameCache;

import org.jetbrains.annotations.Nullable;

public class PlayerUtils {

    public static final String UNKNOWN_PLAYER_NAME = "tempora.unknown.player";
    public static final String UNKNOWN_CAUSE = "tempora.unknown.cause";
    public static final String ERROR = "tempora.unknown.error";

    public static String UUIDToName(String UUIDString) {
        if (!isUUID(UUIDString)) return UUIDString;

        String userName = UsernameCache.getLastKnownUsername(UUID.fromString(UUIDString));
        if (userName == null) return UNKNOWN_PLAYER_NAME;

        return userName;
    }

    // Careful, this tab completes every player who's ever been on the server, not just online ones
    public static List<String> getTabCompletionForPlayerNames(String prefix) {
        List<String> completions = new ArrayList<>();
        if (prefix == null) prefix = "";

        Map<UUID, String> map = UsernameCache.getMap();
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);

        for (String playerName : map.values()) {
            if (playerName.toLowerCase(Locale.ROOT)
                .startsWith(lowerPrefix)) {
                completions.add(playerName);
            }
        }

        return completions;
    }

    // Takes a UUID or the name of anyone who's ever joined, ignoring case. Null if unknown
    public static @Nullable String uuidFromName(String nameOrUUID) {
        if (isUUID(nameOrUUID)) return nameOrUUID;

        for (Map.Entry<UUID, String> entry : UsernameCache.getMap()
            .entrySet()) {
            if (entry.getValue()
                .equalsIgnoreCase(nameOrUUID)) {
                return entry.getKey()
                    .toString();
            }
        }
        return null;
    }

    private static final Pattern UUID_PATTERN = Pattern
        .compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$");

    public static boolean isUUID(String str) {
        return str != null && UUID_PATTERN.matcher(str)
            .matches();
    }

}
