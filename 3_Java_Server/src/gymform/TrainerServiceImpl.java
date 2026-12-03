package gymform;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Server-side implementation of the RMI service (Unit 4.7).
 * Return values (WorkoutReport, RepResult) are Serializable, so RMI can send them (Unit 4.9).
 */
public class TrainerServiceImpl extends UnicastRemoteObject implements TrainerService {
    private static final long serialVersionUID = 1L;

    private final transient RepDAO dao;
    private final transient SessionManager sessions;

    public TrainerServiceImpl(RepDAO dao, SessionManager sessions) throws RemoteException {
        super(Config.RMI_OBJECT_PORT);
        this.dao = dao;
        this.sessions = sessions;
    }

    @Override
    public WorkoutReport getLatestReport() throws RemoteException {
        try {
            int id = dao.latestSessionId();
            return id == -1 ? null : dao.buildReport(id);
        } catch (Exception e) {
            throw new RemoteException("Database error: " + e.getMessage());
        }
    }

    @Override
    public WorkoutReport getSessionReport(int sessionId) throws RemoteException {
        try {
            return dao.buildReport(sessionId);
        } catch (Exception e) {
            throw new RemoteException("Database error: " + e.getMessage());
        }
    }

    @Override
    public float getLiveAngle(String deviceId) {
        return sessions.latestAngle(deviceId);
    }

    @Override
    public float getLiveBackAngle(String deviceId) {
        return sessions.latestBackAngle(deviceId);
    }

    @Override
    public List<String> getActiveDevices() {
        return new ArrayList<>(sessions.activeDevices());
    }

    @Override
    public List<RepResult> getWorstReps(String deviceId, int count) {
        return sessions.worstReps(deviceId, count);
    }

    @Override
    public RepResult undoLastRep(String deviceId) throws RemoteException {
        try {
            RepResult r = sessions.undoLastRep(deviceId);
            if (r != null) System.out.println("[RMI] Trainer undid " + deviceId + " " + r);
            return r;
        } catch (Exception e) {
            throw new RemoteException("Undo failed: " + e.getMessage());
        }
    }
}
