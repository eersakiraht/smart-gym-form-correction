package gymform;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Summary of one session. Built on the server and sent to the trainer console
 * over RMI, so it must be Serializable (Unit 4.9).
 */
public class WorkoutReport implements Serializable {
    private static final long serialVersionUID = 2L;

    public String userName;
    public int sessionId;
    public String deviceId;
    public String startTime;
    public int totalReps;
    public int correctReps;
    public int wrongReps;
    public int tooShallow;       // wrong because not deep enough
    public int tooMuchLean;      // wrong because the back leaned too far
    public double accuracy;      // percent
    public double avgDepth;
    public double bestDepth;
    public Double avgBack;       // null if no back sensor was used
    public Double maxBack;
    public List<RepResult> reps = new ArrayList<>();

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("==========================================================\n");
        sb.append(String.format(" Workout report - %s (session %d)%n", userName, sessionId));
        sb.append(String.format(" Device: %s   Started: %s%n", deviceId, startTime));
        sb.append("----------------------------------------------------------\n");
        sb.append(String.format(" Total reps     : %d%n", totalReps));
        sb.append(String.format(" Correct        : %d%n", correctReps));
        sb.append(String.format(" Wrong          : %d  (too shallow: %d, leaning: %d)%n",
                wrongReps, tooShallow, tooMuchLean));
        sb.append(String.format(" Accuracy       : %.1f%%%n", accuracy));
        sb.append(String.format(" Avg depth      : %.1f deg   (best %.1f)%n", avgDepth, bestDepth));
        if (avgBack != null)
            sb.append(String.format(" Avg back lean  : %.1f deg   (max %.1f)%n", avgBack, maxBack));
        else
            sb.append(" Back lean      : no back sensor\n");
        sb.append("----------------------------------------------------------\n");
        for (RepResult r : reps) sb.append(" ").append(r).append('\n');
        sb.append("==========================================================");
        return sb.toString();
    }
}
