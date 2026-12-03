package gymform;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;

/**
 * Handles one connected ESP32 on its own thread (Unit 4.5 - 4.6).
 * Reads one rep result per line, saves it, and tells Unity.
 *
 * Expected line:  U1|CORRECT|depth=88|time=1450
 *          with back sensor:  U1|WRONG|depth=86|time=1500|back=58|reason=LEAN
 *          reason = OK, DEPTH (not deep enough), LEAN (back leaned too far) or BOTH
 */
public class ClientHandler implements Runnable {
    private final Socket socket;
    private final SessionManager sessions;
    private final UnityBridge unity;

    public ClientHandler(Socket socket, SessionManager sessions, UnityBridge unity) {
        this.socket = socket;
        this.sessions = sessions;
        this.unity = unity;
    }

    @Override
    public void run() {
        InetAddress addr = socket.getInetAddress();          // Unit 4.2: InetAddress
        String ip = addr.getHostAddress();
        String deviceId = null;
        System.out.println("[TCP] Wearable connected from " + ip
                + " on thread " + Thread.currentThread().getName());

        try (Socket s = socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()))) {
            String line;
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                String[] parts = line.split("\\|");
                if (parts.length < 2) continue;

                deviceId = parts[0];
                String result = parts[1];
                float depth = 0;
                int ms = 0;
                Float back = null;
                String reason = null;
                for (int i = 2; i < parts.length; i++) {
                    String[] kv = parts[i].split("=");
                    if (kv.length != 2) continue;
                    switch (kv[0]) {
                        case "depth":  depth = Float.parseFloat(kv[1]); break;
                        case "time":   ms = Integer.parseInt(kv[1]); break;
                        case "back":   back = Float.parseFloat(kv[1]); break;
                        case "reason": reason = kv[1]; break;
                    }
                }

                SessionManager.Session session = sessions.getOrCreate(deviceId, ip);
                RepResult r = sessions.addRep(session, result, depth, back, reason, ms);
                System.out.printf("[REP] %s  %s  (score %d/%d)%n",
                        deviceId, r, session.correctCount, session.repCount);
                unity.sendRep(r, session.repCount, session.correctCount);
            }
        } catch (Exception e) {
            System.out.println("[TCP] Error with " + ip + ": " + e.getMessage());
        } finally {
            System.out.println("[TCP] Wearable disconnected: " + ip);
            if (deviceId != null) sessions.end(deviceId);
        }
    }
}
