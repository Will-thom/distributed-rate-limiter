# Testing Strategy

This project includes a comprehensive testing suite designed to validate the correctness, concurrency behavior, and efficiency of the distributed rate limiter.

The tests focus on verifying three critical properties:

* correctness of rate limiting behavior
* efficiency of the batching strategy
* safety under heavy concurrent access

Because the real datastore is external, the project includes an **in-memory test implementation** of the datastore interface, allowing deterministic and repeatable tests.

---

# Test Infrastructure

The tests rely on the following components:

## FakeDistributedKeyValueStore

An in-memory implementation of the datastore interface used for functional tests.

It simulates the behavior of the real distributed key-value store method:

```
incrementByAndExpire(key, delta, expirationSeconds)
```

This allows the rate limiter to run entirely locally without requiring external infrastructure.

---

## CountingStore

A specialized datastore implementation used to measure how often the limiter interacts with the datastore.

This is used to verify that **batching and local aggregation are functioning correctly**.

---

# Test Categories

The testing suite is divided into several categories.

---

# 1. Basic Rate Limiting Behavior

Test class:

```
RateLimiterBasicTest
```

Purpose:

Validate that the limiter correctly allows requests until the configured limit is reached.

Example scenario:

```
limit = 10
requests = 11
```

Expected behavior:

```
10 allowed
1 rejected
```

This verifies the core functional behavior of the rate limiter.

Example test output:

```
===== Basic Rate Limiter Test =====

Limit: 10
Allowed requests: 10
Rejected requests: 1
```

---

# 2. Batching Efficiency

Test class:

```
RateLimiterBatchingTest
```

Purpose:

Ensure that requests are **batched locally** and do not trigger a datastore call for every request.

The test sends a large number of requests while measuring the number of datastore calls.

Example:

```
Requests sent: 1000
Datastore calls: 8
Batch efficiency: 125 requests per datastore call
```

Expected result:

```
datastore_calls < total_requests
```

This confirms that batching is reducing datastore pressure.

---

# 3. Concurrency Safety

Test class:

```
RateLimiterConcurrencyTest
```

Purpose:

Verify that the limiter behaves correctly under heavy multithreaded access.

The test simulates many threads calling `isAllowed()` concurrently.

Configuration example:

```
Threads: 32
Requests per thread: 1000
Total requests: 32000
```

The test validates that:

* no concurrency exceptions occur
* request accounting remains consistent
* the limiter processes requests safely under high contention

Example output:

```
===== Concurrency Test =====

Threads: 32
Total requests: 32000
Allowed: 32000
Rejected: 0
Execution time (ms): 150
```

---

# Deterministic Testing

Using an in-memory datastore provides several benefits:

* no external dependencies
* deterministic behavior
* fast test execution
* reproducible results

This allows the rate limiter logic to be tested in isolation from infrastructure concerns.

---

# Testing Goals

The testing suite focuses on validating the following system properties:

* correctness of rate limiting decisions
* batching efficiency
* concurrency safety
* stable behavior under load

These tests ensure that the rate limiter behaves predictably before moving to performance benchmarking or real datastore integration.

---

# Running the Tests

Tests can be executed using Maven:

```
mvn test
```

The suite will run all functional and concurrency tests automatically.
