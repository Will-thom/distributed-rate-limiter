# Performance Benchmarking

This project includes a stress testing environment designed to measure the raw throughput of the rate limiter under heavy load.

The goal of the benchmark is to evaluate how well the rate limiter performs under high concurrency while keeping the request path entirely in memory.

Because the distributed datastore is simulated locally, the benchmark focuses on measuring the performance of the **rate limiting algorithm itself** rather than network or datastore latency.

---

# Continuous Stress Benchmark

Test class:

```
RateLimiterStressTest
```

This benchmark generates a continuous stream of requests from multiple worker threads.

Each worker repeatedly calls:

```
isAllowed(clientId, limit)
```

for a fixed duration.

---

# Benchmark Configuration

Key parameters include:

| Parameter | Description                                  |
| --------- | -------------------------------------------- |
| Threads   | Number of worker threads generating requests |
| Duration  | Benchmark runtime                            |
| Limit     | Maximum allowed requests per client          |

Example configuration:

```
threads = CPU cores * 2
duration = 10 seconds
limit = 10,000,000
```

Using a very large limit ensures that the benchmark measures **throughput of the limiter itself**, rather than rate limiting behavior.

---

# Benchmark Workflow

The benchmark proceeds as follows:

```
Start worker threads
      ↓
Begin request generation
      ↓
Each worker repeatedly calls isAllowed()
      ↓
Requests increment local counters
      ↓
Batched updates flushed asynchronously
      ↓
Benchmark stops after configured duration
      ↓
Throughput metrics are calculated
```

---

# Example Output

Example benchmark result:

```
===== Continuous Stress Benchmark =====

Threads: 16
Benchmark duration (ms): 10000
Total requests: 4,850,321
Allowed: 4,850,321
Rejected: 0
Throughput (req/sec): 485000
```

---

# Interpreting Results

Because the benchmark runs entirely in memory using a simulated datastore, it represents the **upper bound performance** of the rate limiter logic.

In real deployments, overall system throughput will also depend on:

* datastore latency
* network overhead
* key distribution strategy
* infrastructure capacity

However, the benchmark confirms that the request path itself is extremely lightweight.

---

# Why Benchmark This Way

Distributed systems are difficult to benchmark realistically without production infrastructure.

This benchmark isolates the core algorithm and validates that:

* request processing is CPU-bound
* local counters scale under concurrency
* batching logic does not become a bottleneck

This provides confidence that the design can support very high request volumes.

---

# Summary

The benchmarking environment demonstrates that the rate limiter:

* scales with CPU cores
* supports high concurrency
* maintains extremely low request overhead
* minimizes distributed datastore pressure

This aligns with the primary design goal of the project:

**a distributed rate limiter capable of supporting extremely high throughput with minimal latency.**
