package gymform;

import java.util.*;

/**
 * Keeps track of every connected wearable while the server runs.
 *
 * Data structures used:
 *  - HashMap<String, Session>    : device id -> its live session (fast lookup)
 *  - Stack<RepResult>            : rep history per session, so the last rep can be undone
 *  - PriorityQueue<RepResult>    : shallowest reps first, to find the worst squats
 *  - CircularBuffer (custom)     : recent thigh angles per device
 */
public class SessionManager {

    /** Live state of one device's workout. */
    public static class Session {
        public final int sessionId;
        public final String deviceId;
        public int repCount = 0;
        public int correctCount = 0;
        public final Stack<RepResult> history = new Stack<>();
        public final PriorityQueue<RepResult> worstReps =
                new PriorityQueue<>(Comparator.comparingDouble(RepResult::getDepth));
        public final CircularBuffer angles = new CircularBuffer(20); // last ~1 second

        Session(int sessionId, String deviceId) {
            this.sessionId = sessionId;
            this.deviceId = deviceId;
        }
    }

    private final Map<String, Session> sessions = new HashMap<>();
    private final RepDAO dao;

    public SessionManager(RepDAO dao) {
        this.dao = dao;
    }

    /** Returns the device's current session, creating one in the database if needed. */
    public synchronized Session getOrCreate(String deviceId, String ip) throws Exception {
        Session s = sessions.get(deviceId);
        if (s == null) {
            int id = dao.createSession(Config.DEFAULT_USER_ID, deviceId, ip);
            s = new Session(id, deviceId);
            sessions.put(deviceId, s);
            System.out.println("[SESSION] New session " + id + " for " + deviceId + " (" + ip + ")");
        }
        return s;
    }

    /** Ends and forgets a device's session (called when it disconnects). */
    public synchronized void end(String deviceId) {
        Session s = sessions.remove(deviceId);
        if (s != null) {
            try { dao.endSession(s.sessionId); } catch (Exception e) { e.printStackTrace(); }
            System.out.println("[SESSION] Ended session " + s.sessionId + " for " + deviceId);
        }
    }

    /** Records a finished rep: saves it to MySQL and updates the in-memory structures. */
    public synchronized RepResult addRep(Session s, String result, float depth,
                                         Float back, String reason, int ms) throws Exception {
        s.repCount++;
        RepResult r = new RepResult(s.sessionId, s.repCount, result, depth, back, reason, ms);
        dao.saveRep(r);
        if (r.isCorrect()) s.correctCount++;
        s.history.push(r);
        s.worstReps.add(r);
        return r;
    }

    /** Removes the most recent rep (Stack pop) from memory and the database. */
    public synchronized RepResult undoLastRep(String deviceId) throws Exception {
        Session s = sessions.get(deviceId);
        if (s == null || s.history.isEmpty()) return null;
        RepResult last = s.history.pop();
        s.worstReps.remove(last);
        s.repCount--;
        if (last.isCorrect()) s.correctCount--;
        dao.deleteRep(last.getRepId());
        return last;
    }

    /** Stores a live angle reading for a device. */
    public synchronized void addAngle(String deviceId, float angle, Float back) {
        Session s = sessions.get(deviceId);
        if (s != null) s.angles.add(angle);
        latestAngles.put(deviceId, angle);
        if (back != null) latestBack.put(deviceId, back);
    }

    private final Map<String, Float> latestAngles = new HashMap<>();
    private final Map<String, Float> latestBack = new HashMap<>();

    public synchronized float latestAngle(String deviceId) {
        return latestAngles.getOrDefault(deviceId, 0f);
    }

    /** Latest back lean, or -1 if this device has no back sensor. */
    public synchronized float latestBackAngle(String deviceId) {
        return latestBack.getOrDefault(deviceId, -1f);
    }

    /** Up to n shallowest reps of the device's session, shallowest first. */
    public synchronized List<RepResult> worstReps(String deviceId, int n) {
        Session s = sessions.get(deviceId);
        List<RepResult> out = new ArrayList<>();
        if (s == null) return out;
        PriorityQueue<RepResult> copy = new PriorityQueue<>(s.worstReps);
        while (!copy.isEmpty() && out.size() < n) out.add(copy.poll());
        return out;
    }

    public synchronized Set<String> activeDevices() {
        return new HashSet<>(sessions.keySet());
    }
}
