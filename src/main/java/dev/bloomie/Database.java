package dev.bloomie;

import dev.bloomie.style.Kind;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Shares what players picked between servers, in MySQL or MariaDB. The driver comes with Paper. All of it happens on a
 * thread of its own, so a slow database never holds up the server.
 */
final class Database {

    /** What a player picked. Null is nothing, and then they have the default style. */
    record Picks(@Nullable String chat, @Nullable String name) {

        @Nullable String of(Kind kind) {
            return kind == Kind.CHAT ? chat : name;
        }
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

    private record Key(UUID player, Kind kind) {
    }

    private static final long RETRY_SECONDS = 10;
    /** Numbers of MySQL and MariaDB for a value that is wrong or too long. Trying it again would not help. */
    private static final Set<Integer> REFUSED = Set.of(1264, 1265, 1292, 1366, 1406);
    /** After a longer pause the connection may be gone, so it is tested first. */
    private static final long IDLE_NANOS = 5_000_000_000L;

    private final Login login;
    private final Logger logger;
    /** Has the picks that did not reach the database before the server stopped. */
    private final Path file;
    /** What comes after the end is dropped, instead of an error for the player. */
    private final ScheduledThreadPoolExecutor thread = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().name("Bloomie database").daemon().factory(), new ThreadPoolExecutor.DiscardPolicy());
    /** While the database is away, picks and questions wait here. With each pick is everything the player has. */
    private final Map<Key, Picks> unsaved = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<@Nullable Picks>> asked = new ConcurrentHashMap<>();
    private @Nullable Connection connection;
    private long usedAt;
    private boolean away;
    private boolean inFile;

    Database(Login login, Logger logger, Path file) {
        this.login = login;
        this.logger = logger;
        this.file = file;
        thread.execute(this::readFile);
        thread.scheduleWithFixedDelay(this::flush, 0, RETRY_SECONDS, TimeUnit.SECONDS);
    }

    Login login() {
        return login;
    }

    /** What is saved about a player: null if there is nothing. If the database is away, the answer comes when it is back. */
    CompletableFuture<@Nullable Picks> load(UUID player) {
        CompletableFuture<@Nullable Picks> answer = new CompletableFuture<>();
        asked.put(player, answer);
        flushSoon();
        return answer;
    }

    /** The player left, so nobody needs the answer any more. */
    void forget(UUID player) {
        asked.remove(player);
    }

    /** Saves one thing a player picked. If the database knows nothing about them, it gets everything they have here. */
    void save(UUID player, Kind kind, Picks here) {
        unsaved.put(new Key(player, kind), here);
        flushSoon();
    }

    private void flushSoon() {
        thread.execute(() -> {
            if (!away) flush();
        });
    }

    private void flush() {
        try {
            if (connection == null) connect();
            for (Map.Entry<Key, Picks> entry : unsaved.entrySet()) write(entry.getKey(), entry.getValue());
            if (inFile && unsaved.isEmpty()) deleteFile();
            for (Map.Entry<UUID, CompletableFuture<@Nullable Picks>> entry : asked.entrySet()) {
                Picks there = read(entry.getKey());
                asked.remove(entry.getKey(), entry.getValue());
                entry.getValue().complete(there);
            }
        } catch (SQLException e) {
            lost(e);
        }
    }

    private @Nullable Picks read(UUID player) throws SQLException {
        try (PreparedStatement query = connect().prepareStatement("SELECT chat, name FROM bloomie_picks WHERE player = ?")) {
            query.setString(1, player.toString());
            try (ResultSet row = query.executeQuery()) {
                return row.next() ? new Picks(row.getString(1), row.getString(2)) : null;
            }
        }
    }

    private void write(Key key, Picks here) throws SQLException {
        String kind = key.kind.key;
        try (PreparedStatement insert = connect().prepareStatement("INSERT INTO bloomie_picks (player, chat, name) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE " + kind + " = VALUES(" + kind + ")")) {
            insert.setString(1, key.player.toString());
            insert.setString(2, here.chat());
            insert.setString(3, here.name());
            insert.executeUpdate();
        } catch (SQLException e) {
            if (!REFUSED.contains(e.getErrorCode())) throw e; // for all of them, so it is tried again later
            logger.warning("The database refuses the " + kind + " colour of " + key.player + ", so it is not saved there: " + e.getMessage());
        }
        // not if they picked something else in the meantime
        unsaved.remove(key, here);
    }

    private Connection connect() throws SQLException {
        long now = System.nanoTime();
        if (connection != null && (now - usedAt < IDLE_NANOS || connection.isValid(2))) {
            usedAt = now;
            return connection;
        }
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
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS bloomie_picks (player CHAR(36) PRIMARY KEY, chat VARCHAR(255), "
                    + "name VARCHAR(255)) CHARACTER SET utf8mb4");
        } catch (SQLException e) {
            close(made);
            throw e;
        }
        connection = made;
        usedAt = System.nanoTime();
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

    /** Gives another database what is not saved yet, for when the login changed. */
    void handOver(Database next) {
        unsaved.forEach((key, here) -> {
            next.unsaved.putIfAbsent(key, here);
            unsaved.remove(key, here);
        });
    }

    /** Saves what is left and hangs up, without waiting for that. */
    void stop() {
        thread.execute(() -> {
            if (!unsaved.isEmpty() && !away) flush();
            writeFile();
            close(connection);
            connection = null;
        });
        thread.shutdown();
    }

    /** Waits for the end after {@link #stop}, but not forever. */
    void await() {
        try {
            if (thread.awaitTermination(5, TimeUnit.SECONDS)) return;
            thread.shutdownNow();
            writeFile();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** One line for each pick, with a tab between the player, chat or name, and what they have for both. */
    private synchronized void writeFile() {
        if (unsaved.isEmpty()) return;
        List<String> lines = unsaved.entrySet().stream().map(entry -> String.join("\t", entry.getKey().player.toString(), entry.getKey().kind.key,
                Objects.requireNonNullElse(entry.getValue().chat(), ""), Objects.requireNonNullElse(entry.getValue().name(), ""))).toList();
        try {
            Path written = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(written, lines);
            Files.move(written, file, StandardCopyOption.REPLACE_EXISTING);
            logger.warning("Picks that did not reach the database: " + lines.size() + ". They are in " + file.getFileName() + " until the next start.");
        } catch (IOException e) {
            logger.warning("Picks that did not reach the database are lost: " + lines.size() + ". " + file.getFileName() + " cannot be written: " + e);
        }
    }

    private void deleteFile() {
        inFile = false;
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            logger.warning(file.getFileName() + " cannot be deleted. Delete it, or its old picks are saved again at the next start: " + e);
        }
    }

    private void readFile() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                String[] parts = line.split("\t", -1);
                if (parts.length != 4) continue;
                unsaved.putIfAbsent(new Key(UUID.fromString(parts[0]), Kind.valueOf(parts[1].toUpperCase(Locale.ROOT))),
                        new Picks(parts[2].isEmpty() ? null : parts[2], parts[3].isEmpty() ? null : parts[3]));
            }
            inFile = true;
        } catch (IOException | IllegalArgumentException e) {
            logger.warning(file.getFileName() + " cannot be read: " + e);
        }
    }
}
