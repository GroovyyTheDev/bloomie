package dev.bloomie;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Shares what players picked between servers, in MySQL or MariaDB. The driver comes with Paper. All of it happens on a
 * thread of its own, so a slow database never holds up the server.
 */
final class Database {

    /** What a player picked. Null is nothing, and then they have the standard style. */
    record Picks(@Nullable String chat, @Nullable String name) {
    }

    record Login(String url, String user, String password) {

        /** Null if the database is turned off. */
        static @Nullable Login read(@Nullable ConfigurationSection section) {
            if (section == null || !section.getBoolean("enabled")) return null;
            return new Login("jdbc:mysql://" + section.getString("host", "localhost") + ":" + section.getInt("port", 3306)
                    + "/" + section.getString("name", "minecraft"), section.getString("user", ""), section.getString("password", ""));
        }

        /** Without the password, for when this ends up in a log. */
        @Override
        public String toString() {
            return url;
        }
    }

    private static final long RETRY_SECONDS = 10;

    private final Login login;
    private final Logger logger;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("Bloomie database").daemon().factory());
    /** Not saved yet. When the database is away for a moment they wait here. */
    private final Map<UUID, Picks> unsaved = new ConcurrentHashMap<>();
    private @Nullable Connection connection;
    private boolean away;

    Database(Login login, Logger logger) {
        this.login = login;
        this.logger = logger;
        thread.scheduleWithFixedDelay(this::flush, 0, RETRY_SECONDS, TimeUnit.SECONDS);
    }

    Login login() {
        return login;
    }

    /** What is saved about a player: null if there is nothing. Fails if the database does not answer. */
    CompletableFuture<@Nullable Picks> load(UUID player) {
        return CompletableFuture.supplyAsync(() -> {
            Picks waiting = unsaved.get(player);
            if (waiting != null) return waiting;
            if (away) throw new IllegalStateException("the database is away");
            try (PreparedStatement query = connect().prepareStatement("SELECT chat, name FROM bloomie_picks WHERE player = ?")) {
                query.setString(1, player.toString());
                try (ResultSet row = query.executeQuery()) {
                    return row.next() ? new Picks(row.getString(1), row.getString(2)) : null;
                }
            } catch (SQLException e) {
                lost(e);
                throw new IllegalStateException(e);
            }
        }, thread);
    }

    void save(UUID player, Picks picks) {
        unsaved.put(player, picks);
        thread.execute(() -> {
            if (!away) flush();
        });
    }

    private void flush() {
        try {
            if (away || connection == null) connect();
            for (Map.Entry<UUID, Picks> entry : unsaved.entrySet()) {
                try (PreparedStatement insert = connect().prepareStatement("REPLACE INTO bloomie_picks (player, chat, name) VALUES (?, ?, ?)")) {
                    insert.setString(1, entry.getKey().toString());
                    insert.setString(2, entry.getValue().chat());
                    insert.setString(3, entry.getValue().name());
                    insert.executeUpdate();
                }
                // not if they picked something else in the meantime
                unsaved.remove(entry.getKey(), entry.getValue());
            }
        } catch (SQLException e) {
            lost(e);
        }
    }

    private Connection connect() throws SQLException {
        if (connection != null && connection.isValid(2)) return connection;
        close(connection);
        connection = null;
        Properties properties = new Properties();
        properties.setProperty("user", login.user());
        properties.setProperty("password", login.password());
        properties.setProperty("connectTimeout", "3000");
        properties.setProperty("socketTimeout", "5000");
        // MySQL 8 without a certificate needs this for its usual kind of password
        properties.setProperty("allowPublicKeyRetrieval", "true");
        Connection made = DriverManager.getConnection(login.url(), properties);
        try (Statement statement = made.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS bloomie_picks "
                    + "(player CHAR(36) PRIMARY KEY, chat VARCHAR(255), name VARCHAR(255))");
        } catch (SQLException e) {
            close(made);
            throw e;
        }
        connection = made;
        logger.info(away ? "The database works again." : "Connected to the database.");
        away = false;
        return made;
    }

    private void lost(SQLException e) {
        close(connection);
        connection = null;
        if (!away) {
            logger.warning("The database cannot be used right now, so players keep what they had on this server: " + e.getMessage());
        }
        away = true;
    }

    private static void close(@Nullable Connection connection) {
        if (connection == null) return;
        try {
            connection.close();
        } catch (SQLException ignored) {
            // it was broken already
        }
    }

    /** Saves what is left and hangs up. */
    void stop() {
        thread.execute(() -> {
            if (!unsaved.isEmpty() && !away) flush();
            if (!unsaved.isEmpty()) logger.warning(unsaved.size() + " players have picks that did not reach the database.");
            close(connection);
            connection = null;
        });
        thread.shutdown();
        try {
            if (!thread.awaitTermination(5, TimeUnit.SECONDS)) thread.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
