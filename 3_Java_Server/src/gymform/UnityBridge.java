package gymform;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/**
 * Sends messages to the Unity avatar over UDP (Config.UNITY_HOST, normally this laptop).
 *
 * Messages:
 *   ANGLE|<thigh>|<back or -1>          e.g. ANGLE|72.4|-1
 *   REP|<result>|<depth>|<total>|<correct>|<back or -1>|<reason>
 *        e.g. REP|WRONG|86|5|4|58|LEAN
 */
public class UnityBridge {
    private final DatagramSocket socket;
    private final InetAddress unityHost;

    public UnityBridge() throws Exception {
        socket = new DatagramSocket();
        unityHost = InetAddress.getByName(Config.UNITY_HOST);   // 127.0.0.1 unless set
    }

    public void send(String msg) {
        try {
            byte[] data = msg.getBytes();
            socket.send(new DatagramPacket(data, data.length, unityHost, Config.UNITY_PORT));
        } catch (Exception e) {
            // Unity not running is fine - just skip
        }
    }

    public void sendAngle(float thigh, Float back) {
        send(String.format("ANGLE|%.1f|%.1f", thigh, back == null ? -1f : back));
    }

    public void sendRep(RepResult r, int total, int correct) {
        float back = r.getBackAngle() == null ? -1f : r.getBackAngle();
        send(String.format("REP|%s|%.0f|%d|%d|%.0f|%s",
                r.getResult(), r.getDepth(), total, correct, back, r.getReason()));
    }
}
