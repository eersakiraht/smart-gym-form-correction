package gymform;

import java.net.InetAddress;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/**
 * Starts everything:
 *   1. checks MySQL (JDBC)
 *   2. RMI registry + TrainerService
 *   3. UDP receiver for live angles
 *   4. multi-threaded TCP server for rep results
 */
public class ServerMain {
    public static void main(String[] args) throws Exception {
        System.out.println("=== Smart Gym Form Correction Server ===");

        // Unit 4.2: InetAddress - show this laptop's name and IP
        InetAddress local = InetAddress.getLocalHost();
        System.out.println("[NET] Host: " + local.getHostName() + "   IP: " + local.getHostAddress());
        System.out.println("[NET] The ESP32 finds this server automatically on port " + Config.TCP_PORT);

        // 1. Database
        RepDAO dao = new RepDAO();
        dao.testConnection();

        SessionManager sessions = new SessionManager(dao);
        UnityBridge unity = new UnityBridge();

        // 2. RMI (Unit 4.7 - 4.8)
        Registry registry = LocateRegistry.createRegistry(Config.RMI_PORT);
        registry.rebind(Config.RMI_NAME, new TrainerServiceImpl(dao, sessions));
        System.out.println("[RMI] TrainerService bound in registry on port " + Config.RMI_PORT);

        // 3. UDP live angles (Unit 4.3)
        new Thread(new UdpAngleReceiver(sessions, unity), "udp-angles").start();

        // 4. TCP rep results (Unit 4.4 - 4.6)
        new Thread(new TcpServer(sessions, unity), "tcp-server").start();

        System.out.println("[OK] Server running. Unity gets updates on UDP " + Config.UNITY_PORT);
    }
}
