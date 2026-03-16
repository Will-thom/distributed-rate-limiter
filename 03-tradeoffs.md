# Engineering Trade-offs in a Distributed High-Throughput Rate Limiter

Designing a distributed rate limiter for extremely high request volumes requires balancing several competing concerns:

* scalability
* request latency
* datastore load
* implementation complexity
* accuracy guarantees

In large-scale distributed systems, it is rarely possible to optimize all of these dimensions simultaneously. As a result, practical implementations often require deliberate engineering trade-offs.

This implementation prioritizes **high throughput, low latency, and minimal datastore pressure**, while accepting some degree of **approximate accuracy**.

The following sections describe the main design decisions and the trade-offs involved.

---

## 1. Approximate Counting vs Exact Counting

This implementation provides **approximate rate limiting** rather than exact request counts.

### Reason

Requests are first aggregated locally in memory and only periodically flushed to the distributed datastore.

Because updates are asynchronous and batched, the global distributed counter does not immediately reflect every individual request.

### Consequence

A client may temporarily exceed the configured request limit by a small margin.

For example, if a batch threshold of 100 is used, a node may process several additional requests before the aggregated delta is flushed to the datastore.

### Benefit

This design dramatically reduces the number of distributed datastore operations and allows the system to support extremely high throughput.

Without batching, every request would require a network call to the datastore, making the system unable to scale to very high request volumes.

---

## 2. Sharded Counters vs Single Global Counter

Instead of maintaining a single distributed counter per client, this design distributes increments across multiple **sharded counters**.

Example key pattern:

```
rate:<clientId>:<shard>
```

Example for client `xyz`:

```
rate:xyz:0
rate:xyz:1
rate:xyz:2
rate:xyz:3
```

### Reason

A single distributed counter can become a **hot key** when a client generates high request volumes.

Hot keys create contention and may overload a single datastore partition.

### Benefit

Sharding distributes write operations across multiple datastore partitions, improving scalability and reducing contention.

This pattern is commonly used in distributed counting systems to avoid bottlenecks.

---

## 3. Local Aggregation vs Immediate Writes

In this implementation, requests increment **local in-memory counters first**.

Distributed updates are performed only when a batching threshold is reached.

### Reason

Every distributed datastore call requires a network round-trip.

If every request triggered a write operation, the rate limiter itself would become the system bottleneck.

### Example

```
100M requests per minute
flush threshold = 100
```

This reduces datastore writes to approximately:

```
1M writes per minute
```

### Benefit

Local aggregation dramatically reduces datastore traffic and enables the system to scale to extremely high request rates.

---

## 4. Fixed Window vs Sliding Window

The system uses a **fixed time window** enforced through datastore key expiration (TTL).

Example:

```
TTL = 60 seconds
```

### Reason

Sliding window rate limiters require maintaining timestamped request history or more complex distributed state.

This significantly increases storage requirements and coordination complexity.

### Consequence

Fixed window rate limiting may allow small bursts at window boundaries.

For example:

```
500 requests at second 59
500 requests at second 61
```

This results in a temporary burst exceeding the nominal rate.

### Benefit

The fixed window approach simplifies the design and leverages the datastore's native expiration mechanisms.

This reduces system complexity while still satisfying the requirement of limiting requests over a 60-second period.

---

## 5. LongAdder vs Atomic Counters

The local counter implementation uses **LongAdder** instead of a single atomic counter.

### Reason

Atomic counters experience heavy contention under high concurrency because all threads compete to update the same memory location.

### Benefit

LongAdder distributes increments across multiple internal cells.

Threads update different cells independently, significantly reducing contention and improving throughput in multi-threaded environments.

This makes LongAdder particularly suitable for high-frequency counters.

---

## 6. Asynchronous Flush vs Synchronous Updates

Distributed counter updates are performed by a **background flush worker**.

### Reason

Performing distributed writes synchronously during request processing would introduce network latency into the critical request path.

### Benefit

The request path remains entirely CPU-bound, performing only local memory operations.

Asynchronous flushing allows distributed coordination to occur outside the request path, preserving low latency and high throughput.

---

## 7. Bounded Flush Queue vs Unbounded Queue

The flush queue that stores pending counter deltas is bounded.

### Reason

Under extreme load conditions, an unbounded queue could grow indefinitely and eventually exhaust available memory.

### Consequence

If the queue becomes full, some flush operations may be dropped.

### Benefit

A bounded queue protects the system from memory exhaustion.

Because the system is designed to be approximate, dropping a small number of flush updates under extreme conditions is considered acceptable.

---

## 8. Local State Caching vs Stateless Operation

The system maintains **local key state objects** for each active client identifier.

### Reason

Maintaining local state enables fast request evaluation without requiring datastore access.

### Consequence

If a system sees a large number of unique client identifiers, the local state map may grow over time.

### Mitigation

Inactive keys can be periodically evicted using time-based cleanup strategies.

### Benefit

Local caching significantly reduces request latency and avoids repeated datastore lookups.

---

## When NOT to Use This Design

Although this architecture is highly scalable and efficient for very high throughput systems, it is not appropriate for every scenario.

The design intentionally sacrifices strict accuracy in order to achieve high scalability and low request latency.

### Strict Enforcement Requirements

If a system requires strict guarantees that a client will **never exceed a configured request limit**, this design may not be appropriate.

Because requests are batched locally and flushed asynchronously, temporary bursts above the limit are possible.

Examples of systems that may require stricter enforcement include:

* financial transaction APIs
* payment authorization systems
* fraud detection services

In such environments, stronger consistency guarantees may be required.

---

### Low Traffic Systems

For systems with relatively low request volumes, the complexity of this architecture may not be justified.

A simpler approach such as:

```
incrementByAndExpire(key, 1)
```

may be easier to maintain and operate.

---

### Strong Consistency Requirements

This design relies on **eventual consistency** between nodes.

If all nodes must share an exact view of request counts in real time, stronger coordination mechanisms may be required.

Possible alternatives include:

* centralized rate limiting services
* distributed locks
* strongly consistent counters

These approaches improve accuracy but increase latency and operational complexity.

---

### Very Small Rate Limits

If rate limits are extremely small (for example, 5 requests per minute), batching may introduce relatively large inaccuracies.

In such cases, more precise algorithms such as sliding window counters may be more appropriate.

---

# Summary

This architecture focuses on the following priorities:

* minimizing request latency
* supporting extremely high throughput
* preventing datastore bottlenecks
* maintaining safe behavior under heavy concurrency

The system intentionally sacrifices strict accuracy in favor of **massive scalability and operational resilience**.

This trade-off is common in large-scale distributed infrastructure systems where performance and reliability are critical.
