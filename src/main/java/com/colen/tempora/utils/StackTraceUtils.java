package com.colen.tempora.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class StackTraceUtils {

    // Enough to see which mod made a change, small enough for the whole trace to fit in one chat line
    private static final int STACK_TRACE_DEPTH = 64;

    // Trace text -> ID so each distinct trace gets hashed once. Thread safe since blocks change on other mods' threads
    // too. Cleared if it gets this big, which only costs re-hashing. Keys are whole traces, a few KB each, so it stays
    // small
    private static final int MAX_CACHED_IDS = 1_000;
    private static final ConcurrentHashMap<String, Long> IDS = new ConcurrentHashMap<>();

    public static String getCallingClassChain() {
        StackTraceElement[] stack = Thread.currentThread()
            .getStackTrace();

        List<String> classNames = new ArrayList<>();

        final int SKIP = 4;

        for (int i = SKIP; i < stack.length && classNames.size() < STACK_TRACE_DEPTH; i++) {
            StackTraceElement e = stack[i];
            if (isReflection(e.getClassName())) continue;

            String entry = e.getClassName() + "#" + e.getMethodName() + ":" + e.getLineNumber();

            classNames.add(entry);
        }

        return String.join(" -> ", classNames);
    }

    // Java's own frames for a reflective call. Their class names change after a few calls and every run (e.g.
    // GeneratedMethodAccessor105), so with them in the same code gives a new trace each time
    private static boolean isReflection(String className) {
        return className.startsWith("sun.reflect.") || className.startsWith("jdk.internal.reflect.")
            || className.equals("java.lang.reflect.Method");
    }

    // Trace ID, the first 8 bytes of its SHA-256. Same trace always gets the same ID across restarts and servers, so a
    // stored ID always means the same trace
    public static long getID(String callingClassChain) {
        Long cached = IDS.get(callingClassChain);
        if (cached != null) return cached;

        long id = hash(callingClassChain);
        if (IDS.size() >= MAX_CACHED_IDS) IDS.clear();
        IDS.put(callingClassChain, id);
        return id;
    }

    // Trace as chat lines, most recent call first, e.g. "0. Chunk#func_150807_a:640", each with its line number in the
    // trace. Used for the hover on the server and printing the whole trace on the client

    private static long hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8));
            long id = 0;
            for (int i = 0; i < 8; i++) id = (id << 8) | (digest[i] & 0xFF);
            return id;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }
}
