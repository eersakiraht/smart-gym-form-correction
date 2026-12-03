package gymform;

/**
 * Custom data structure: a fixed-size circular (ring) buffer.
 * Keeps the most recent N angle readings; when full, the oldest is overwritten.
 * Used for the live angle and its moving average.
 */
public class CircularBuffer {
    private final float[] data;
    private int head = 0;    // next write position
    private int count = 0;   // how many values are stored

    public CircularBuffer(int capacity) {
        data = new float[capacity];
    }

    public synchronized void add(float value) {
        data[head] = value;
        head = (head + 1) % data.length;
        if (count < data.length) count++;
    }

    /** Most recently added value (0 if empty). */
    public synchronized float latest() {
        if (count == 0) return 0;
        return data[(head - 1 + data.length) % data.length];
    }

    /** Average of the stored values (0 if empty). */
    public synchronized float average() {
        if (count == 0) return 0;
        float sum = 0;
        for (int i = 0; i < count; i++) sum += data[i];
        return sum / count;
    }

    public synchronized int size() { return count; }
    public int capacity() { return data.length; }
}
