package gymform;

import java.net.DatagramPacket;
import java.net.DatagramSocket;

/**
 * Receives live angles from the ESP32 over UDP (Unit 4.3) and passes them on to Unity.
 * UDP is used here because speed matters more than an occasional lost packet.
 *
 * Expected packet:  U1|THIGH=72.4          (later: U1|THIGH=72.4|BACK=31.0)
 */
public class UdpAngleReceiver implements Runnable {
    private final SessionManager sessions;
    private final UnityBridge unity;

    public UdpAngleReceiver(SessionManager sessions, UnityBridge unity) {
        this.sessions = sessions;
        this.unity = unity;
    }

    @Override
    public void run() {
        try (DatagramSocket socket = new DatagramSocket(Config.UDP_PORT)) {
            System.out.println("[UDP] Listening for live angles on port " + Config.UDP_PORT);
            byte[] buf = new byte[256];
            while (true) {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                socket.receive(packet);
                String msg = new String(packet.getData(), 0, packet.getLength()).trim();
                handle(msg);
            }
        } catch (Exception e) {
            System.out.println("[UDP] Stopped: " + e.getMessage());
        }
    }

    private void handle(String msg) {
        String[] parts = msg.split("\\|");
        if (parts.length < 2) return;
        String deviceId = parts[0];
        Float thigh = null, back = null;
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].startsWith("THIGH=")) thigh = parse(parts[i].substring(6));
            else if (parts[i].startsWith("BACK=")) back = parse(parts[i].substring(5));
        }
        if (thigh == null) return;
        sessions.addAngle(deviceId, thigh, back);
        unity.sendAngle(thigh, back);
    }

    private Float parse(String s) {
        try { return Float.parseFloat(s); } catch (NumberFormatException e) { return null; }
    }
}
