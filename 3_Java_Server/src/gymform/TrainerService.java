package gymform;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Remote interface for the trainer console (Unit 4.7).
 * Every method can be called from another program/computer through RMI.
 */
public interface TrainerService extends Remote {

    /** Full report for the most recent session. */
    WorkoutReport getLatestReport() throws RemoteException;

    /** Full report for a chosen session id. */
    WorkoutReport getSessionReport(int sessionId) throws RemoteException;

    /** Current live thigh angle of a device, e.g. "U1". */
    float getLiveAngle(String deviceId) throws RemoteException;

    /** Current live back lean of a device, or -1 if it has no back sensor. */
    float getLiveBackAngle(String deviceId) throws RemoteException;

    /** Devices that are connected right now. */
    List<String> getActiveDevices() throws RemoteException;

    /** The shallowest reps of the device's current session. */
    List<RepResult> getWorstReps(String deviceId, int count) throws RemoteException;

    /** Removes the last rep of a device (if it was miscounted). */
    RepResult undoLastRep(String deviceId) throws RemoteException;
}
