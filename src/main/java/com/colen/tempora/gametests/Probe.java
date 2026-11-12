package com.colen.tempora.gametests;

import java.util.concurrent.CompletableFuture;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;

/** Reads persisted events off the server thread, retrying until assertions pass. */
public final class Probe<T> {

    private final GameTestHelper helper;
    private CompletableFuture<T> pending;
    private T latest;

    public Probe(GameTestHelper helper, String name) {
        this.helper = helper;
    }

    public T poll(TestQueries.Query<T> query) {
        if (pending == null) pending = CompletableFuture.supplyAsync(() -> {
            try {
                return TestQueries.run(query);
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
        helper.assertTrue(pending.isDone(), "waiting for database read");
        latest = pending.join();
        pending = null;
        return latest;
    }

    public T latest() {
        return latest;
    }
}
