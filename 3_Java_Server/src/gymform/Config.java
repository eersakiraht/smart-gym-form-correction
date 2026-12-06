package gymform;

/**
 * All settings in one place.
 *
 * Running in Eclipse: change the default DB_PASSWORD below to your MySQL root password.
 * Running in Docker : everything is set by environment variables in docker-compose.yml,
 *                     so nothing here needs editing.
 */
public class Config {
    // ---- MySQL (JDBC) ----
    public static final String DB_URL      = env("GYM_DB_URL", "jdbc:mysql://localhost:3306/gymform");
    public static final String DB_USER     = env("GYM_DB_USER", "root");
    public static final String DB_PASSWORD = env("GYM_DB_PASSWORD", "YOUR_MYSQL_PASSWORD");
    public static final int    DEFAULT_USER_ID = 1;   // first user in the users table

    // ---- Network ports ----
    public static final int TCP_PORT   = 6000;   // ESP32 -> server: rep results
    public static final int UDP_PORT   = 5005;   // ESP32 -> server: live angles
    public static final int UNITY_PORT = 6001;   // server -> Unity
    public static final int WEB_PORT   = 6002;   // server -> web browsers (WebSocket)
    public static final int RMI_PORT   = 1099;   // trainer console
    public static final String RMI_NAME = "TrainerService";

    // Where Unity runs. 127.0.0.1 in Eclipse; host.docker.internal inside Docker.
    public static final String UNITY_HOST = env("GYM_UNITY_HOST", "127.0.0.1");

    // Port the RMI object itself listens on. 0 = any free port (fine in Eclipse);
    // Docker fixes it to 1100 so it can be published.
    public static final int RMI_OBJECT_PORT = Integer.parseInt(env("GYM_RMI_OBJECT_PORT", "0"));

    // ---- Server ----
    public static final int THREAD_POOL_SIZE = 5;  // max wearables at once

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return (v == null || v.isEmpty()) ? fallback : v;
    }
}
