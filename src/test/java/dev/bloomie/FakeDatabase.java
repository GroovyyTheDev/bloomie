package dev.bloomie;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Stands in for MySQL. It knows the two statements that Bloomie uses, and can go away or refuse a value. */
final class FakeDatabase implements Driver {

    /** What the players picked: chat, name. */
    final Map<String, String[]> rows = new ConcurrentHashMap<>();
    volatile boolean away;
    volatile String refused;

    static FakeDatabase start() throws SQLException {
        FakeDatabase database = new FakeDatabase();
        DriverManager.registerDriver(database);
        return database;
    }

    void stop() throws SQLException {
        DriverManager.deregisterDriver(this);
    }

    private void answer() throws SQLException {
        if (away) throw new SQLException("the database is away");
    }

    @Override
    public Connection connect(String url, Properties properties) throws SQLException {
        answer();
        return fake(Connection.class, (method, values) -> switch (method) {
            case "isValid" -> !away;
            case "createStatement" -> fake(Statement.class, (update, sql) -> update.equals("executeQuery") ? found(null) : 0);
            case "prepareStatement" -> statement((String) values[0]);
            default -> null;
        });
    }

    private PreparedStatement statement(String sql) {
        String[] row = new String[3];
        return fake(PreparedStatement.class, (method, values) -> {
            switch (method) {
                case "setString" -> row[(int) values[0] - 1] = (String) values[1];
                case "executeQuery" -> {
                    answer();
                    return found(rows.get(row[0]));
                }
                case "executeUpdate" -> {
                    answer();
                    if (refused != null && (refused.equals(row[1]) || refused.equals(row[2]))) throw new SQLException("Incorrect string value", "HY000", 1366);
                    String[] picks = rows.computeIfAbsent(row[0], id -> new String[]{row[1], row[2]});
                    if (sql.startsWith("REPLACE") || sql.contains("UPDATE chat =")) picks[0] = row[1];
                    if (sql.startsWith("REPLACE") || sql.contains("UPDATE name =")) picks[1] = row[2];
                    return 1;
                }
                default -> {
                }
            }
            return null;
        });
    }

    private static ResultSet found(String[] row) {
        return fake(ResultSet.class, (method, values) -> switch (method) {
            case "next" -> row != null;
            case "getString" -> row[(int) values[0] - 1];
            default -> null;
        });
    }

    private interface Answers {
        Object to(String method, Object[] values) throws SQLException;
    }

    private static <T> T fake(Class<T> type, Answers answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader() == null ? FakeDatabase.class.getClassLoader() : type.getClassLoader(),
                new Class<?>[]{type}, (self, method, values) -> answers.to(method.getName(), values)));
    }

    @Override
    public boolean acceptsURL(String url) {
        return url.startsWith("jdbc:mysql:");
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties properties) {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion() {
        return 1;
    }

    @Override
    public int getMinorVersion() {
        return 0;
    }

    @Override
    public boolean jdbcCompliant() {
        return false;
    }

    @Override
    public Logger getParentLogger() {
        return Logger.getGlobal();
    }
}
