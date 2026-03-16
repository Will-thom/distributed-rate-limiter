# Concurrency Model

High-throughput rate limiters must be designed with concurrency as a primary concern.

In modern distributed systems, thousands or even millions of requests may attempt to update the same rate limit key concurrently. A naive implementation using a shared counter or synchronized blocks quickly becomes a scalability bottleneck.

This project implements a concurrency model designed to support extremely high request volumes while minimizing contention.

---

# The Concurrency Challenge

A typical rate limiter must handle requests like:

```
Client → RateLimiter → Datastore
```

Under heavy load, this can produce severe contention:

* multiple threads updating the same counter
* frequent datastore writes
* lock contention
* increased request latency

A naive implementation might perform a datastore update for every request:

```
incrementByAndExpire(key, 1)
```

While correct, this approach does not scale under heavy load.

---

# Design Goals

The concurrency strategy in this project focuses on the following goals:

* minimize synchronization
* avoid global locks
* reduce datastore pressure
* maintain extremely fast request paths

To achieve these goals, the rate limiter combines **local aggregation** with **asynchronous distributed updates**.

---

# Local Counters

Instead of immediately updating the datastore, each node maintains **local request counters**.

Incoming requests increment these local counters first.

```
Request
   ↓
Local Counter Increment
   ↓
Batch Update Later
```

This dramatically reduces the number of datastore operations required.

---

# Batching Strategy

Local counters accumulate request increments and periodically flush them to the datastore in batches.

```
Requests
   ↓
Local aggregation
   ↓
Batch update to datastore
```

Batching provides several benefits:

* reduces network traffic
* lowers datastore load
* improves throughput
* reduces request latency

---

# Thread Safety

The local counters are designed to support concurrent updates from many threads.

Key design characteristics include:

* lock-free or low-contention counters
* atomic operations
* minimal synchronization on the request path

This ensures that the rate limiter remains efficient even under heavy multi-threaded access.

---

# Contention Reduction

The architecture minimizes contention in two critical ways:

### 1. Local Aggregation

Multiple threads update local counters rather than a shared distributed resource.

### 2. Batched Distributed Updates

Updates to the datastore are grouped together rather than executed individually.

These techniques significantly reduce the cost of coordination across threads and nodes.

---

# Consistency Model

Because updates are batched and applied asynchronously, the system follows an **eventual consistency model**.

This means:

* temporary inaccuracies are possible
* short bursts above the limit may occur
* the system converges to the correct state over time

This trade-off is intentional and allows the system to achieve far higher throughput.

---

# Why This Model Scales

The request path remains extremely lightweight:

```
Request
   ↓
Local counter increment
   ↓
Return decision
```

The expensive operation — updating the distributed datastore — occurs **outside the critical request path**.

This architecture allows the rate limiter to scale with:

* CPU cores
* number of application nodes
* available datastore capacity

---

# Relationship with the Test Suite

The concurrency model is validated through dedicated tests.

These include:

* multi-threaded concurrency tests
* batching efficiency tests
* continuous stress benchmarks

These tests confirm that the system behaves correctly under heavy concurrent access.

---

# Summary

The concurrency model of this rate limiter is designed for extremely high throughput environments.

By combining:

* local aggregation
* batching
* asynchronous datastore updates

the system minimizes contention and maximizes scalability.

This approach is common in large-scale distributed infrastructure where throughput and latency are more critical than strict real-time consistency.
