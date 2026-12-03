package gymform;

import java.sql.*;

/**
 * All database work (Unit 4.10 - 4.12: JDBC, driver, connection, SQL queries).
 * Uses PreparedStatement for every query.
 */
public class RepDAO {

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(Config.DB_URL, Config.DB_USER, Config.DB_PASSWORD);
    }

    /** Checks the database is reachable at startup. */
    public void testConnection() throws SQLException {
        try (Connection c = connect()) {
            System.out.println("[DB] Connected to MySQL: " + c.getMetaData().getDatabaseProductVersion());
        }
    }

    /** Creates a new session row and returns its id. */
    public int createSession(int userId, String deviceId, String deviceIp) throws SQLException {
        String sql = "INSERT INTO sessions (user_id, device_id, device_ip) VALUES (?, ?, ?)";
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, userId);
            ps.setString(2, deviceId);
            ps.setString(3, deviceIp);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    /** Marks a session as finished. */
    public void endSession(int sessionId) throws SQLException {
        String sql = "UPDATE sessions SET end_time = CURRENT_TIMESTAMP WHERE session_id = ?";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, sessionId);
            ps.executeUpdate();
        }
    }

    /** Saves one rep and stores the generated rep_id back into the object. */
    public void saveRep(RepResult r) throws SQLException {
        String sql = "INSERT INTO reps (session_id, rep_no, result, depth_angle, back_angle, reason, duration_ms) "
                   + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, r.getSessionId());
            ps.setInt(2, r.getRepNo());
            ps.setString(3, r.getResult());
            ps.setFloat(4, r.getDepth());
            if (r.getBackAngle() == null) ps.setNull(5, Types.FLOAT);
            else ps.setFloat(5, r.getBackAngle());
            ps.setString(6, r.getReason());
            ps.setInt(7, r.getDurationMs());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) r.setRepId(keys.getInt(1));
            }
        }
    }

    /** Deletes one rep (used by "undo last rep"). */
    public void deleteRep(int repId) throws SQLException {
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement("DELETE FROM reps WHERE rep_id = ?")) {
            ps.setInt(1, repId);
            ps.executeUpdate();
        }
    }

    /** Id of the most recent session, or -1 if none. */
    public int latestSessionId() throws SQLException {
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement("SELECT MAX(session_id) FROM sessions");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            int id = rs.getInt(1);
            return rs.wasNull() ? -1 : id;
        }
    }

    /** Builds a full report for one session using SQL queries. */
    public WorkoutReport buildReport(int sessionId) throws SQLException {
        WorkoutReport rep = new WorkoutReport();
        rep.sessionId = sessionId;

        try (Connection c = connect()) {
            // session + user info
            String info = "SELECT u.name, s.device_id, s.start_time FROM sessions s "
                        + "JOIN users u ON s.user_id = u.user_id WHERE s.session_id = ?";
            try (PreparedStatement ps = c.prepareStatement(info)) {
                ps.setInt(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;   // no such session
                    rep.userName = rs.getString(1);
                    rep.deviceId = rs.getString(2);
                    rep.startTime = rs.getTimestamp(3).toString();
                }
            }

            // totals with aggregate SQL
            String stats = "SELECT COUNT(*), "
                         + "SUM(CASE WHEN result = 'CORRECT' THEN 1 ELSE 0 END), "
                         + "AVG(depth_angle), MAX(depth_angle), "
                         + "SUM(CASE WHEN reason IN ('DEPTH','BOTH') THEN 1 ELSE 0 END), "
                         + "SUM(CASE WHEN reason IN ('LEAN','BOTH') THEN 1 ELSE 0 END), "
                         + "AVG(back_angle), MAX(back_angle) "
                         + "FROM reps WHERE session_id = ?";
            try (PreparedStatement ps = c.prepareStatement(stats)) {
                ps.setInt(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    rep.totalReps = rs.getInt(1);
                    rep.correctReps = rs.getInt(2);
                    rep.wrongReps = rep.totalReps - rep.correctReps;
                    rep.avgDepth = rs.getDouble(3);
                    rep.bestDepth = rs.getDouble(4);
                    rep.tooShallow = rs.getInt(5);
                    rep.tooMuchLean = rs.getInt(6);
                    double avgBack = rs.getDouble(7);
                    rep.avgBack = rs.wasNull() ? null : avgBack;
                    double maxBack = rs.getDouble(8);
                    rep.maxBack = rs.wasNull() ? null : maxBack;
                    rep.accuracy = rep.totalReps == 0 ? 0 : 100.0 * rep.correctReps / rep.totalReps;
                }
            }

            // every rep in order
            String list = "SELECT rep_id, rep_no, result, depth_angle, back_angle, reason, duration_ms "
                        + "FROM reps WHERE session_id = ? ORDER BY rep_no";
            try (PreparedStatement ps = c.prepareStatement(list)) {
                ps.setInt(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        float back = rs.getFloat(5);
                        Float backAngle = rs.wasNull() ? null : back;
                        RepResult r = new RepResult(sessionId, rs.getInt(2), rs.getString(3),
                                                    rs.getFloat(4), backAngle, rs.getString(6), rs.getInt(7));
                        r.setRepId(rs.getInt(1));
                        rep.reps.add(r);
                    }
                }
            }
        }
        return rep;
    }
}
