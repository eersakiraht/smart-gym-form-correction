package gymform;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-threaded TCP server (Unit 4.4 - 4.6).
 * ServerSocket accepts wearables; a fixed thread pool gives each one its own ClientHandler.
 */
public class TcpServer implements Runnable {
    private final SessionManager sessions;
    private final UnityBridge unity;
    private final ExecutorService pool = Executors.newFixedThreadPool(Config.THREAD_POOL_SIZE);

    public TcpServer(SessionManager sessions, UnityBridge unity) {
        this.sessions = sessions;
        this.unity = unity;
    }

    @Override
    public void run() {
        try (ServerSocket server = new ServerSocket(Config.TCP_PORT)) {
            System.out.println("[TCP] Waiting for wearables on port " + Config.TCP_PORT
                    + " (thread pool size " + Config.THREAD_POOL_SIZE + ")");
            while (true) {
                Socket client = server.accept();          // blocks until an ESP32 connects
                pool.execute(new ClientHandler(client, sessions, unity));
            }
        } catch (Exception e) {
            System.out.println("[TCP] Server stopped: " + e.getMessage());
        } finally {
            pool.shutdown();
        }
    }
}
