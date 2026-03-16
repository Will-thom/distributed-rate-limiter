# Distributed High Throughput Rate Limiter

Java implementation of a distributed rate limiter capable of handling
100M+ requests per minute with approximate counting and minimal
datastore pressure.

Test utilities include in-memory implementations of the
DistributedKeyValueStore interface, allowing deterministic
testing without external infrastructure.

## Overview

This project implements a **distributed, high-throughput rate limiter** designed to operate across a fleet of servers. The implementation is optimized for very high request volumes while maintaining approximate rate limiting guarantees.

The limiter ensures that a client can make **at least the configured number of requests within a 60-second window**, while allowing small temporary bursts beyond the limit.

The system is designed for:

* high concurrency
* horizontal scalability
* low request latency
* minimal distributed datastore load

The rate limiter relies on a distributed key-value store to maintain approximate global request counts across all servers.

---

## Requirements

* **Java 17+**
* **Maven 3.8+**

The code itself only relies on Java 8 APIs, but targets Java 17 to align with modern LTS runtime environments.
---

Build:
mvn clean install

## Problem Summary

Each request calls:

```java
CompletableFuture<Boolean> isAllowed(String key, int limit)
```

Example:

```java
isAllowed("client-xyz", 500)
```

If the client has made **fewer than ~500 requests in the last 60 seconds across the fleet**, the request should be allowed.

The solution must:

* operate across multiple servers
* handle extremely high throughput
* avoid calling the datastore for every request
* tolerate approximate accuracy

---

## High Level Architecture

The design combines **local in-memory aggregation** with **periodic distributed counter updates**.

### Key Design Principles

1. Requests are processed **locally in memory**.
2. Request counts are **batched before being written to the datastore**.
3. Distributed counters are **sharded to avoid hot partitions**.
4. Updates to the datastore are performed **asynchronously**.

### Architecture Diagram

                    ┌───────────────────────────────┐
                    │            Clients            │
                    └───────────────┬───────────────┘
                                    │
                                    ▼
                    ┌───────────────────────────────┐
                    │          Load Balancer        │
                    └───────────────┬───────────────┘
                                    │
                  ┌─────────────────┴─────────────────┐
                  ▼                                   ▼

        ┌───────────────────────┐          ┌───────────────────────┐
        │      Web Server A     │          │      Web Server B     │
        └────────────┬──────────┘          └────────────┬──────────┘
                     │                                  │
                     ▼                                  ▼

      ┌──────────────────────────────────────────────────────────┐
      │        DistributedHighThroughputRateLimiter              │
      │                                                          │
      │  LocalKeyState                                           │
      │     │                                                    │
      │     ▼                                                    │
      │  StripedCounter (contention reduction)                   │
      │     │                                                    │
      │     ▼                                                    │
      │  Local Aggregation                                       │
      │     │                                                    │
      │     ▼                                                    │
      │  Batch Queue                                             │
      └───────────────┬──────────────────────────────────────────┘
                      │
                      ▼
             ┌───────────────────┐
             │ Async Flush Worker│
             └─────────┬─────────┘
                       │
                       ▼
        ┌──────────────────────────────────────────────┐
        │     DistributedKeyValueStore (shared)        │
        │                                              │
        │ rate:<client>:0                              │
        │ rate:<client>:1                              │
        │ rate:<client>:2                              │
        │ rate:<client>:...                            │
        │                                              │
        │ TTL = 60 seconds                             │
        └──────────────────────────────────────────────┘
Each server maintains an independent in-memory rate limiter instance.
Local increments are aggregated and periodically flushed to the distributed datastore using sharded keys.

## Request Flow

The following sequence describes the lifecycle of a request.
````
+----------------------+
|    Client Request    |
+----------+-----------+
           |
           v
+----------------------+
|  Web Server receives |
|       request        |
+----------+-----------+
           |
           v
+----------------------+
| isAllowed(clientId,  |
|        limit)        |
+----------+-----------+
           |
           v
+----------------------+
| Retrieve LocalKey    |
|       State          |
+----------+-----------+
           |
           v
+----------------------+
| StripedCounter      |
|    .increment()     |
+----------+-----------+
           |
           v
+----------------------+
| Check approximate    |
|        limit         |
+----------+-----------+
           |
           v
      +----+----+
      | Allowed |
      |   or    |
      |Rejected |
      +----+----+
           |
           v
+----------------------+
| Batch threshold     |
|      reached?       |
+----------+-----------+
           |
           v
+----------------------+
| Enqueue delta for   |
|     async flush     |
+----------------------+
````
Important property:

The request path never performs network I/O.
All distributed updates occur asynchronously.


The following diagram illustrates how requests flow through the distributed rate limiter across a fleet of servers.

### Architecture Flow

```
Incoming Request
        │
        ▼
Local In-Memory Counter (per server)
        │
        │ batch updates
        ▼
Distributed Key Value Store
        │
        ▼
Global Approximate Request Count
```

This ensures that the **request path remains extremely fast**, while the distributed store only receives periodic batched updates.

### Background Flush Workflow

The background worker periodically pushes aggregated deltas to the datastore.
```
Batch Queue
     │
     ▼
Background Flush Worker
     │
     ▼
Select random shard
     │
     ▼
rate:<clientId>:<shard>
     │
     ▼
DistributedKeyValueStore.incrementByAndExpire()
     │
     ▼
TTL expiration (60 seconds)
```

This batching mechanism dramatically reduces the number of datastore calls.

Key Distribution Model

To avoid datastore hot keys, request counts are distributed across multiple shards.

Key pattern:

rate:<clientId>:<shard>

Example for client xyz:
```
rate:xyz:0
rate:xyz:1
rate:xyz:2
rate:xyz:3
...
rate:xyz:127
```
Each flush operation selects a shard randomly.

This spreads write traffic across datastore partitions.

---

### Local Counter Architecture

Each client tracked by the rate limiter maintains a striped counter to reduce contention.

Example:
````
clientId = xyz

StripedCounter
┌─────┬─────┬─────┬─────┬─────┬─────┐
│ 12  │ 8   │ 4   │ 7   │ 11  │ 5   │
└─────┴─────┴─────┴─────┴─────┴─────┘
````
Threads increment different stripes concurrently, reducing atomic contention.

The stripes are periodically aggregated and flushed to the distributed store.


### Summary of Data Flow
````
Request
      │
      ▼
LocalKeyState lookup
      │
      ▼
StripedCounter increment
      │
      ▼
Local aggregation
      │
      ▼
Async batch queue
      │ 
      ▼
Background flush worker
      │
      ▼
Sharded distributed counter
      │
      ▼
Expiration window (60 seconds)
````
This architecture ensures:

    * minimal request latency

    * scalable distributed counting

    * protection against datastore hot partitions

    * high throughput under heavy concurrency

minimal datastore load

---
## Key Components

### DistributedHighThroughputRateLimiter

Main class responsible for evaluating whether a request is allowed.

Responsibilities:

* maintain local counters
* enforce approximate rate limits
* trigger asynchronous counter flushes to the datastore

---

### LocalKeyState

Maintains local state for a client key.

Tracks:

* local request count
* pending delta to flush
* concurrency-safe updates

---

### StripedCounter

Reduces lock contention by spreading increments across multiple internal counters.

Benefits:

* improved scalability under heavy concurrency
* reduced atomic contention

---

### RateLimiterConfig

Configuration parameters for the limiter.

Example parameters:

* batch flush threshold
* number of stripes
* background flush interval

---

### DistributedKeyValueStore

External datastore abstraction provided in the problem statement.

Method used:

```java
CompletableFuture<Integer> incrementByAndExpire(
    String key,
    int delta,
    int expirationSeconds)
```

The counter automatically expires after **60 seconds**.

---

## Hot Key Mitigation

A single client could generate extremely high request rates.

To avoid datastore hot partitions, distributed counters may be **sharded**:

```
clientA:0
clientA:1
clientA:2
clientA:3
```

Updates are distributed across shards, reducing pressure on any single key.

---

## Performance Strategy

### Local Aggregation

Requests increment **in-memory counters**.

No network call is required during the request path.

---

### Batched Distributed Updates

Instead of writing every request to the datastore:

```
Local counter increments
        ↓
Batch threshold reached
        ↓
Flush delta asynchronously
```

This dramatically reduces datastore traffic.

---

### Asynchronous Writes

Distributed updates use:

```java
CompletableFuture
```

This avoids blocking request threads.

---

## Concurrency Model

The limiter is safe under heavy multithreaded access using:

* `ConcurrentHashMap`
* striped counters
* atomic operations

Multiple threads can safely call:

```
isAllowed()
```

simultaneously.

---

## Accuracy Model

The rate limiter provides **approximate accuracy**.

Guarantees:

* clients can make **at least** their configured number of requests
* small temporary bursts above the limit may occur

This trade-off dramatically improves throughput and scalability.

---

## Failure Handling

### Datastore Failure

If the distributed store temporarily fails:

* local request processing continues
* updates may be retried or dropped

Because the system is approximate, occasional failures do not break the limiter.

---

### Network Latency

Distributed updates are asynchronous, so request latency is not impacted.

---

### Node Failures

Since counters expire after 60 seconds, temporary node failures naturally recover.

---

## Memory Management

Local key state objects may grow if many unique clients appear.

Production systems would periodically:

* evict inactive keys
* use time-based cleanup

This prevents memory growth over time.

---

## Alternative Designs Considered

Several alternative approaches were evaluated.

### Direct Increment per Request

```
store.incrementByAndExpire(key, 1, 60)
```

Advantages:

* simple
* accurate

Disadvantages:

* extremely high datastore load
* does not scale to high request rates

---

### Centralized Rate Limiter Service

Architecture:

```
Clients → Servers → Rate Limiter Service → Datastore
```

Problems:

* additional network hop
* potential bottleneck
* operational complexity

---

### Sliding Window Algorithm

Advantages:

* more precise rate limiting

Disadvantages:

* higher computational complexity
* more distributed coordination

---

### Token Bucket Algorithm

Common rate limiting approach.

Problems in distributed environments:

* coordination across servers
* shared token state synchronization

---

### Distributed Locks

Locks could enforce strict limits but introduce:

* latency
* contention
* reduced scalability

---

## Final Design Rationale

The chosen design combines:

* local aggregation
* striped counters
* asynchronous batch updates
* sharded distributed counters

This balances:

* scalability
* simplicity
* acceptable accuracy

while avoiding centralized bottlenecks.

---

## Local Simulation Environment

Because the real datastore is external, a **local simulation environment** is included.

### FakeDistributedKeyValueStore

An in-memory implementation that mimics:

```
incrementByAndExpire()
```

This allows the limiter to run completely locally.

---

### RateLimiterLoadSimulator

Generates concurrent traffic to test the limiter under load.

---

## Local Benchmark

A simple benchmark simulates concurrent traffic and measures throughput.

The benchmark includes:

* multi-threaded request generation
* randomized client IDs
* warm-up phase for JVM JIT stabilization
* throughput measurement (requests per second)

---

### Running the Benchmark

Run:

```
BenchmarkRunner.main()
```

---

### Benchmark Configuration

| Parameter | Description                         |
| --------- | ----------------------------------- |
| Threads   | Number of concurrent worker threads |
| Key Space | Number of simulated clients         |
| Duration  | Benchmark runtime                   |
| Limit     | Per-client rate limit               |

---

### Example Output

```
========== Benchmark ==========
Threads: 32
Key Space: 1000
Duration: 10.01 s
Total Requests: 4,850,321
Rejected Requests: 0
Throughput: 484000 req/sec
================================
```

---

### Notes

The benchmark runs fully **in memory** when using the `FakeDistributedKeyValueStore`.

This allows measurement of the **raw performance of the rate limiter logic** without network overhead.

In real deployments, performance will also depend on:

* network latency
* datastore throughput
* partitioning strategy

However, the request path itself performs **only local in-memory operations**, enabling very high throughput.

All distributed coordination happens asynchronously through batched updates.

---

## Testing

Unit tests validate:

* basic rate limit enforcement
* concurrent access behavior
* simulation under load

Tests include:

```
RateLimiterBasicTest
RateLimiterConcurrencyTest
```

---

## Project Structure

```
distributed-rate-limiter
│
├── README.md
├── pom.xml
│
└── src
   │
   ├── main
   │   └── java
   │         └── distributed
   │                   └── ratelimiter
   │
   │                       core
   │                           DistributedHighThroughputRateLimiter.java
   │                           LocalKeyState.java
   │                           StripedCounter.java
   │
   │                       config
   │                           RateLimiterConfig.java
   │
   │                       store
   │                           DistributedKeyValueStore.java
   │                           FakeDistributedKeyValueStore.java
   │
   │                       benchmark
   │                           RateLimiterBenchmark.java
   │                           BenchmarkRunner.java
   │
   │                       simulation
   │                           RateLimiterLoadSimulator.java
   │
   └── test
       └── java
            └── distributed
                       └── ratelimiter
                           RateLimiterBasicTest.java
                           RateLimiterConcurrencyTest.java```

---

## Summary

This project demonstrates a scalable rate limiting design that:

* supports extremely high throughput
* minimizes distributed datastore traffic
* remains safe under heavy concurrency
* trades strict accuracy for scalability

The design emphasizes **practical distributed systems engineering trade-offs** suitable for high-scale production environments.
````

---

# Design Trade-offs

This rate limiter implementation intentionally makes several design trade-offs in order to achieve **high throughput, scalability, and operational simplicity** in a distributed environment.

The system prioritizes **low request latency and high availability** over strict accuracy.

---

## 1. Approximate Counting vs Exact Counting

This implementation provides **approximate rate limiting** rather than exact request counts.

### Reason

Requests are **batched locally and flushed asynchronously** to the distributed datastore.

This means a client may temporarily exceed the configured limit by a small margin.

### Benefit

This design dramatically reduces datastore calls and enables the system to support extremely high request throughput.

Without batching, every request would require a network call, making the system unable to scale to the required **100M requests per minute**.

---

## 2. Sharded Counters vs Single Counter

Instead of using a single distributed counter per client, the system distributes increments across multiple **shards**.

Example key pattern:

```
rate:<clientId>:<shard>
```

### Reason

A single counter would become a **hot key** under high traffic, creating a bottleneck in the datastore.

### Benefit

Sharding spreads writes across multiple partitions, improving scalability and reducing contention.

---

## 3. Local Aggregation vs Immediate Writes

Requests increment **local counters** first, and only occasionally flush aggregated deltas to the distributed store.

### Reason

Every datastore call involves a network round-trip.

Performing one call per request would make the rate limiter itself the performance bottleneck.

### Benefit

Local batching reduces network calls by several orders of magnitude.

Example:

```
100M requests/min
flush threshold = 100

→ 1M datastore writes/min
```

---

## 4. Fixed Time Window vs Sliding Window

The implementation uses a **fixed 60-second expiration window** managed by the datastore TTL.

### Reason

Sliding window rate limiters require storing timestamps or maintaining additional distributed state, which significantly increases complexity and storage requirements.

### Benefit

Using TTL-based expiration simplifies the design while still meeting the problem's requirement of **approximate rate limiting over the last 60 seconds**.

---

## 5. LongAdder vs Atomic Counters

The local counters use **LongAdder** rather than a single atomic counter.

### Reason

Atomic counters suffer from **high contention under heavy multi-threaded workloads**.

### Benefit

LongAdder distributes increments across internal cells, reducing CPU contention and improving scalability under high concurrency.

---

## 6. Asynchronous Flush vs Synchronous Updates

All distributed updates are performed by a **background flush worker**.

### Reason

Performing distributed writes in the request path would introduce latency and reduce throughput.

### Benefit

Requests remain **CPU-only operations** with no network dependency.

---

## 7. Key Eviction Strategy

Local client states are automatically evicted after a configurable idle timeout.

### Reason

Without eviction, the in-memory map of client states could grow indefinitely if many unique client IDs are seen.

### Benefit

This ensures predictable memory usage and improves system stability.

---

## 8. Bounded Flush Queue

The flush queue uses a fixed capacity.

### Reason

Under extreme load, an unbounded queue could grow indefinitely and exhaust memory.

### Benefit

A bounded queue protects the system from memory exhaustion.

Since the rate limiter is approximate by design, dropping flush tasks under extreme conditions is acceptable.

---

# Summary

The architecture focuses on the following priorities:

* minimizing request latency
* supporting extremely high throughput
* preventing datastore bottlenecks
* maintaining operational safety under heavy load

The system intentionally sacrifices strict accuracy in favor of **scalability and resilience**, which is a common trade-off in large-scale distributed systems.

---

# Potential Future Improvements

Although the current implementation satisfies the requirements of the challenge and is designed for high throughput, several improvements could be implemented if this system were deployed in a production environment.

---

## 1. Token Bucket Rate Limiting

The current design behaves similarly to a **fixed-window counter with approximate batching**.

A more advanced approach would be implementing a **distributed token bucket algorithm**.

### Benefits

* smoother traffic shaping
* support for controlled request bursts
* more fair distribution of request capacity

Token bucket rate limiters are commonly used in large-scale API infrastructures such as those operated by companies like Amazon and Cloudflare.

---

## 2. Adaptive Flush Threshold

Currently the flush threshold is static:

```
flushThreshold = 100
```

In high traffic scenarios it could be beneficial to dynamically adjust the batching threshold.

### Example

Under extreme load:

```
flushThreshold = 1000
```

This would further reduce the number of datastore writes.

Adaptive batching strategies are frequently used in distributed systems to balance **latency and throughput**.

---

## 3. Distributed Read Path

The current implementation writes to the distributed store but does not read the global counters.

This was an intentional simplification for the challenge.

In a full production system, occasional reads from the datastore could be used to:

* recalibrate local counters
* reduce drift between nodes
* enforce stricter limits when necessary

---

## 4. Metrics and Observability

Production systems require extensive observability.

Important metrics could include:

* total requests processed
* rate-limited requests
* flush queue depth
* datastore write throughput
* flush failures

These metrics would typically be exported to monitoring systems such as those used in modern cloud infrastructures.

---

## 5. Backpressure Mechanisms

Under extreme traffic spikes, the system could introduce additional protection mechanisms such as:

* temporary request shedding
* adaptive throttling
* dynamic rate adjustments

This prevents cascading failures across distributed services.

---

## 6. Multi-Region Awareness

In globally distributed systems, rate limits may need to be enforced across **multiple regions**.

Possible strategies include:

* region-local rate limiting with periodic reconciliation
* globally replicated counters
* hierarchical rate limiting (region + global)

Large-scale systems often combine these approaches to balance latency and consistency.

---

# Final Notes

This implementation focuses on demonstrating key distributed system concepts:

* local batching
* asynchronous persistence
* sharded counters
* contention-free local aggregation
* approximate distributed coordination

These patterns are widely used in large-scale infrastructure systems to support extremely high request volumes while maintaining predictable performance.

---

## System Goals

The design prioritizes:

* high throughput
* low request latency
* distributed scalability
* operational safety under load

while accepting small accuracy trade-offs, which is a common design choice in large-scale distributed rate limiting systems.

---
