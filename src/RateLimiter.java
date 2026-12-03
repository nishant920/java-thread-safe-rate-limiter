import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.locks.ReentrantLock;

public class RateLimiter {

    private static final long ONE_SECOND_IN_NANOS = 1_000_000_000L;

    private final int maxRequestsPerSecond;
    private final Deque<Long> requestTimestamps;
    private final ReentrantLock lock;

    // Constructor: runs when you do `new RateLimiter(5)` to set up the object
    public RateLimiter(int maxRequestsPerSecond) {
        if (maxRequestsPerSecond <= 0) {
            throw new IllegalArgumentException("Limit must be greater than 0");
        }
        this.maxRequestsPerSecond = maxRequestsPerSecond;
        this.requestTimestamps = new ArrayDeque<>();
        this.lock = new ReentrantLock();
    }

    public boolean allowRequest() {
        lock.lock();
        try {
            long now = System.nanoTime();

            // 1. Remove timestamps older than 1 second from the front of the queue
            while (!requestTimestamps.isEmpty() && (now - requestTimestamps.peekFirst()) >= ONE_SECOND_IN_NANOS) {
                requestTimestamps.pollFirst();
            }

            // 2. If we are still under the limit, record this call and allow it
            if (requestTimestamps.size() < maxRequestsPerSecond) {
                requestTimestamps.addLast(now);
                return true;
            }

            // 3. Limit reached for the current 1-second window -> reject
            return false;
        } finally {
            lock.unlock();
        }
    }
}
