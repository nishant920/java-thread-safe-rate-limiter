# Rate Limiter (`boolean allowRequest()`)

A thread-safe, client-side rate limiter in Java that enforces **no more than `N` calls per second** to an external sales-channel API.

---

## 1. Understanding the Problem Statement (Initial Doubts vs. Reality)

When reading the problem statement for the first time, it is easy to misread three subtle points:

1. **Who is calling whom?**
   - *Initial thought:* Multiple external channels are calling our system, and we block them if they send too many requests.
   - *Actual requirement:* **Our system** is the client making **outbound** API calls *to* external sales channels (e.g., Shopify, Amazon). The external channel enforces a limit of `N` calls/sec on us—if we exceed it, the channel blocks us. So we are building a **client-side (outbound) rate limiter** to throttle ourselves.

2. **What does "blocked" mean (permanent vs. temporary)?**
   - *Initial thought:* If the limit is exceeded, the rate limiter should put the caller in a separate "blocked" state for some cooldown duration.
   - *Actual requirement:* *"the channel blocks us"* is the consequence of not rate-limiting. Our `allowRequest()` method simply returns `true` if fewer than `N` calls were made in the current 1-second window, and `false` otherwise. Rejection is **inherently temporary**—as soon as old calls age out of the 1-second window, `allowRequest()` returns `true` again.

3. **What does "one shared rate limiter" mean?**
   - *Initial thought:* One global rate limiter shared across all sales channels.
   - *Actual requirement:* `allowRequest()` takes **no arguments** (no `channelId`). "One shared rate limiter" means **all threads inside our system** calling a given channel must share **the same** `RateLimiter(N)` instance (otherwise `T` threads each having their own limiter would send `T * N` calls/sec). In a multi-channel system, we would keep one shared `RateLimiter` instance *per channel*.

### Real-Life Analogy
Imagine **20 employees (threads)** in an office who all need to call **one strict supplier (external API)** that allows at most **5 calls per second** (`N = 5`). If all 20 employees dial whenever they want, the supplier blocks the company. Instead, we place **one shared gatekeeper (`RateLimiter`)** at the phone line. Before dialing, every employee asks the gatekeeper `allowRequest()`. Only if fewer than 5 calls were approved in the last second does the gatekeeper say `true` and count the call; otherwise it says `false`.

---

## 2. Fixed Window vs. Sliding Window Log

### Fixed Window Counter
A Fixed Window divides time into discrete 1-second buckets (e.g., `[0.0s, 1.0s)`, `[1.0s, 2.0s)`), using `currentTimeMillis() / 1000` and resetting a counter when the second changes.

**The Boundary Burst Problem:**
Suppose `N = 5` calls/sec:
- At `0.95s`, we make **5** calls → allowed (bucket `0` has 5/5).
- At `1.05s`, the clock crosses into bucket `1`, resetting the counter to `0`. We make **5** more calls → allowed (bucket `1` has 5/5).
- **Result:** We just sent **10 calls in 0.10 seconds** (`2 * N` burst across the boundary), which can still get us blocked by the external API.

### Sliding Window Log (Preferred)
A Sliding Window Log stores the exact timestamps of **allowed** requests in a FIFO queue (`Deque<Long>`). Whenever `allowRequest()` is called at time `now`:
1. Evict all timestamps from the front of the queue where `now - timestamp >= 1 second`.
2. If `queue.size() < N`, add `now` to the back and return `true`.
3. Otherwise, do **not** add `now` and return `false`.

**Why Sliding Window Log is preferred here:**
- **No boundary bursts:** In *any* rolling 1-second interval—no matter where it starts—at most `N` requests can ever be allowed.
- **Exact & deterministic:** Rejected calls are never added to the log, so memory stays bounded to `O(N)`.
- **Safe under clock changes:** Using `System.nanoTime()` (monotonic time) avoids bugs from OS wall-clock jumps (NTP adjustments).

*(Trade-off: Sliding Window Log uses `O(N)` memory per limiter. For very large `N`—like millions of requests/sec—a Sliding Window Counter or Token Bucket is more memory-efficient, but for per-second external API limits, Sliding Window Log is exact, simple, and interview-friendly.)*

---

## 3. Concurrency Design

Because multiple threads call `allowRequest()` simultaneously, the sequence **"evict expired timestamps → check size → append timestamp"** is a compound check-then-act operation. Without synchronization, two threads could both see `size == N - 1` and both return `true`, exceeding `N`.

We guard the queue with a `ReentrantLock` so the entire check-and-update executes atomically.

---

## 4. Complexity

- **Time Complexity:** `O(1)` amortized per `allowRequest()` call (each allowed timestamp is added once and evicted at most once; worst-case `O(N)` on a single call if all `N` previous entries expire at once).
- **Space Complexity:** `O(N)` — the `ArrayDeque` holds at most `N` timestamps because rejected requests are never stored.

---

## 5. Project Structure & How to Run

```text
src/
├── RateLimiter.java   # Thread-safe Sliding Window Log rate limiter
└── Main.java          # Single-threaded & 20-thread concurrency verification
```

### Run from IntelliJ
Open `src/Main.java` and click the **Run ▶** button next to `main`.

### Run from Terminal
```bash
javac -d out src/RateLimiter.java src/Main.java
java -cp out Main
```

`Main.java` verifies:
1. **Single-threaded:** With `N = 3`, the first 3 calls return `true`, the next 2 return `false`, and after waiting `1.05s` the next call returns `true`.
2. **Multi-threaded:** 20 threads fire simultaneously (coordinated with `CountDownLatch`) against a shared `RateLimiter(5)`—only **5** calls are allowed and **15** are rejected.

