package gymform;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * One squat. Serializable so it can be sent to the trainer console over RMI (Unit 4.9).
 */
public class RepResult implements Serializable {
    private static final long serialVersionUID = 2L;

    private int repId;             // database id (filled after saving)
    private final int sessionId;
    private final int repNo;
    private final String result;   // CORRECT or WRONG
    private final float depth;     // deepest thigh angle
    private final Float backAngle; // biggest back lean (null without the back sensor)
    private final String reason;   // OK, DEPTH, LEAN or BOTH
    private final int durationMs;
    private final LocalDateTime time;

    public RepResult(int sessionId, int repNo, String result, float depth,
                     Float backAngle, String reason, int durationMs) {
        this.sessionId = sessionId;
        this.repNo = repNo;
        this.result = result;
        this.depth = depth;
        this.backAngle = backAngle;
        this.reason = reason == null ? (isCorrectResult(result) ? "OK" : "DEPTH") : reason;
        this.durationMs = durationMs;
        this.time = LocalDateTime.now();
    }

    private static boolean isCorrectResult(String r) { return "CORRECT".equals(r); }

    public boolean isCorrect() { return isCorrectResult(result); }

    public int getRepId() { return repId; }
    public void setRepId(int repId) { this.repId = repId; }
    public int getSessionId() { return sessionId; }
    public int getRepNo() { return repNo; }
    public String getResult() { return result; }
    public float getDepth() { return depth; }
    public Float getBackAngle() { return backAngle; }
    public String getReason() { return reason; }
    public int getDurationMs() { return durationMs; }
    public LocalDateTime getTime() { return time; }

    /** Human-readable reason for the console. */
    public String reasonText() {
        switch (reason) {
            case "DEPTH": return "go deeper";
            case "LEAN":  return "leaning too far";
            case "BOTH":  return "too shallow + leaning";
            default:      return "good form";
        }
    }

    @Override
    public String toString() {
        String back = backAngle == null ? "  -  " : String.format("%3.0f", backAngle);
        return String.format("Rep %2d: %-7s depth=%3.0f  back=%s  time=%4dms  (%s)",
                repNo, result, depth, back, durationMs, reasonText());
    }
}
