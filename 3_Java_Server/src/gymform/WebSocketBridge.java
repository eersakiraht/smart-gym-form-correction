package gymform;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Sends the same messages as UnityBridge to web browsers through a WebSocket
 * (port 6002), because a web page cannot receive UDP.
 *
 * The Unity web build on GitHub Pages connects to ws://localhost:6002 on the
 * laptop that runs this server, so the online avatar moves with the real sensors.
 *
 * Plain Java (no libraries): one thread accepts browsers, each browser gets a
 * small reader thread that only notices when it disconnects.
 */
public class WebSocketBridge implements Runnable {
    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";   // fixed by the WebSocket standard

    private final List<OutputStream> clients = new CopyOnWriteArrayList<>();

    @Override
    public void run() {
        try (ServerSocket server = new ServerSocket(Config.WEB_PORT)) {
            System.out.println("[WEB] Browsers get live data on ws://localhost:" + Config.WEB_PORT);
            while (true) {
                Socket s = server.accept();
                new Thread(() -> handle(s), "web-client").start();
            }
        } catch (Exception e) {
            System.out.println("[WEB] WebSocket not available: " + e.getMessage());
        }
    }

    /** Handshake, then wait until the browser closes the connection. */
    private void handle(Socket s) {
        OutputStream out = null;
        try {
            s.setTcpNoDelay(true);
            InputStream in = s.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String key = null, line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                if (line.toLowerCase().startsWith("sec-websocket-key:")) key = line.substring(18).trim();
            }
            out = s.getOutputStream();
            if (key == null) {                       // a normal web request, not a WebSocket
                out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                s.close();
                return;
            }
            byte[] sha1 = MessageDigest.getInstance("SHA-1").digest((key + GUID).getBytes(StandardCharsets.US_ASCII));
            String accept = Base64.getEncoder().encodeToString(sha1);
            out.write(("HTTP/1.1 101 Switching Protocols\r\n"
                    + "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            clients.add(out);
            System.out.println("[WEB] Browser connected from " + s.getInetAddress().getHostAddress());

            while (in.read() != -1) { /* ignore anything the browser sends */ }
        } catch (Exception e) {
            // browser closed or network dropped
        } finally {
            if (out != null) clients.remove(out);
            try { s.close(); } catch (Exception ignored) { }
        }
    }

    /** Sends one text message to every connected browser. */
    public void broadcast(String msg) {
        if (clients.isEmpty()) return;
        byte[] data = msg.getBytes(StandardCharsets.UTF_8);
        byte[] header = data.length < 126
                ? new byte[] { (byte) 0x81, (byte) data.length }
                : new byte[] { (byte) 0x81, 126, (byte) (data.length >> 8), (byte) data.length };
        for (OutputStream out : clients) {
            try {
                synchronized (out) {
                    out.write(header);
                    out.write(data);
                    out.flush();
                }
            } catch (Exception e) {
                clients.remove(out);                 // browser tab closed
            }
        }
    }
}
