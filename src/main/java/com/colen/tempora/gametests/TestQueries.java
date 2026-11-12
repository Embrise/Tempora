package com.colen.tempora.gametests;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import com.colen.tempora.loggers.generic.GenericLogger;

final class TestQueries {

    private static final ThreadLocal<Map<GenericLogger<?>, Connection>> CONNECTIONS = new ThreadLocal<>();

    interface Query<T> {

        T run() throws Exception;
    }

    static <T> T run(Query<T> query) throws Exception {
        Map<GenericLogger<?>, Connection> connections = new HashMap<>();
        CONNECTIONS.set(connections);
        try {
            return query.run();
        } finally {
            CONNECTIONS.remove();
            for (Connection connection : connections.values()) connection.close();
        }
    }

    static Connection connection(GenericLogger<?> logger) throws SQLException {
        Map<GenericLogger<?>, Connection> connections = CONNECTIONS.get();
        if (connections == null) throw new IllegalStateException("No test read scope");
        Connection connection = connections.get(logger);
        if (connection == null) {
            connection = logger.getDatabaseManager()
                .getReadOnlyConnection();
            connections.put(logger, connection);
        }
        return connection;
    }
}
