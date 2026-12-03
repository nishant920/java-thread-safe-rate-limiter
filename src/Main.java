import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class Main {

    public static void main(String[] args) throws InterruptedException {
        testSingleThreaded();
        testMultiThreaded();
    }

    private static void testSingleThreaded() throws InterruptedException {
        System.out.println("=== Test 1: Single-Threaded (limit = 3/sec) ===");
        RateLimiter limiter = new RateLimiter(3);

        for (int i = 1; i <= 5; i++) {
            System.out.println("Call " + i + " allowed? " + limiter.allowRequest());
        }

        System.out.println("Waiting 1.05 seconds for the window to slide...");
        Thread.sleep(1050);

        System.out.println("Call after 1s allowed? " + limiter.allowRequest());
        System.out.println();
    }

    private static void testMultiThreaded() throws InterruptedException {
        System.out.println("=== Test 2: Multi-Threaded (20 threads, limit = 5/sec) ===");
        int limit = 5;
        int totalThreads = 20;

        RateLimiter sharedLimiter = new RateLimiter(limit);
        CountDownLatch startSignal = new CountDownLatch(1);
        CountDownLatch doneSignal = new CountDownLatch(totalThreads);
        AtomicInteger allowedCount = new AtomicInteger(0);

        for (int i = 0; i < totalThreads; i++) {
            Thread worker = new Thread(() -> {
                try {
                    startSignal.await(); // wait so all 20 threads fire at the exact same time
                    if (sharedLimiter.allowRequest()) {
                        allowedCount.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneSignal.countDown();
                }
            });
            worker.start();
        }

        startSignal.countDown(); // release all 20 threads at once!
        doneSignal.await();      // wait for all 20 threads to finish

        System.out.println("Total threads: " + totalThreads);
        System.out.println("Allowed calls: " + allowedCount.get() + " (expected: " + limit + ")");
    }
}
