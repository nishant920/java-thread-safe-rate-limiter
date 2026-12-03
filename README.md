# Rate Limiter (`boolean allowRequest()`)

A thread-safe, client-side rate limiter in Java that allows no more than `N` outbound calls in any rolling one-second window to an external sales-channel API.

---

## 1. Understanding the Problem (Initial Doubts)

When I first read the problem statement, I had a few questions about what was actually required:

1. **Who is calling whom?**
   - **My initial understanding:** Multiple external channels were calling our system, and we needed to block them if they sent too many requests.
   - **What I understood:** Our system is the client making outbound API calls to external sales channels (for example, Shopify or Amazon). The external channel enforces a limit of `N` calls per second, so we need to control our own outgoing requests.

2. **Does exceeding the limit block a caller permanently?**
   - **My initial understanding:** The caller might need to enter a separate blocked state for a cooldown period.
   - **What I understood:** `allowRequest()` simply returns `true` when fewer than `N` requests remain in the current rolling one-second window, and `false` when the limit has been reached. A rejected request is not stored. Once older accepted requests become more than one second old, new requests can be accepted again.

3. **What does one shared rate limiter mean?**
   - **My initial understanding:** One global rate limiter should be shared across every external sales channel.
   - **What I understood:** All threads making requests to the same channel must use the same `RateLimiter` instance. If each thread had its own limiter, each could allow up to `N` requests, defeating the shared limit. In a system that communicates with multiple channels, a separate shared limiter could be maintained for each channel.

---

## 2. Fixed Window vs. Sliding Window Log

### Fixed Window Counter

A fixed-window counter divides time into separate one-second buckets, such as `[0.0s, 1.0s)` and `[1.0s, 2.0s)`. The counter resets when the next bucket begins.

**The boundary-burst problem:**

Suppose `N = 5` calls per second:

- At `0.95s`, 5 calls are made and allowed in the first bucket.
- At `1.05s`, the next bucket has started, so another 5 calls are allowed.
- This permits 10 calls in just 0.10 seconds, even though the intended limit is 5 calls in any rolling one-second period.

### Sliding Window Log (Implemented)

The implementation stores the timestamps of accepted requests in a FIFO queue (`Deque<Long>`). Whenever `allowRequest()` is called:

1. Remove timestamps from the front of the queue that are at least one second old.
2. If the queue size is less than `N`, add the current timestamp and return `true`.
3. Otherwise, leave the queue unchanged and return `false`.

**Why I chose the Sliding Window Log:**

- **Avoids boundary bursts:** It enforces the limit over a rolling one-second window, rather than resetting at fixed clock boundaries.
- **Tracks accepted requests:** Rejected requests are not added to the queue.
- **Uses monotonic time:** `System.nanoTime()` measures elapsed time and is not affected by wall-clock changes.

**Trade-off:** The queue uses `O(N)` space per limiter. This approach is straightforward and accurate for the per-second limits targeted by this project.

---

## 3. Concurrency and Thread Safety

Multiple threads can call `allowRequest()` at the same time. The operations **remove expired timestamps → check the queue size → add the new timestamp** must happen together as one uninterrupted step.

I used Java's `ReentrantLock` to protect this step:

- `lock.lock()` makes threads wait in line so only one thread at a time can clean the queue, check the limit, and add a timestamp. This prevents two threads from seeing the same open slot and both returning `true`.
- `lock.unlock()` is placed inside a `finally` block so the lock is always released when the method finishes, even if an unexpected error occurs.

In `Main.java` (the multi-threaded test), I also used:

- `CountDownLatch` to hold the worker threads until the test releases them, and to wait until they finish.
- `AtomicInteger` to count accepted requests safely across threads.

---

## 4. Complexity

- **Time complexity:** `O(1)` amortized per `allowRequest()` call. Each accepted timestamp is added once and removed at most once. A single call can take `O(N)` time if it removes `N` expired timestamps.
- **Space complexity:** `O(N)`, because the queue stores at most `N` accepted timestamps.
