# Rate Limiting in High-Throughput Distributed Systems

Modern backend systems frequently need to protect shared resources such as APIs, authentication services, and payment gateways from excessive request traffic.

Rate limiting is a fundamental mechanism used to enforce fairness and protect infrastructure.

Typical goals of a rate limiter include:

- preventing abuse
- ensuring fair resource usage
- protecting downstream services
- maintaining system stability under heavy load

However, implementing rate limiting becomes significantly more complex in **distributed environments**.

## The Distributed Challenge

In a single-node system, rate limiting is relatively simple:


requests_per_client_last_minute <= limit


But in a distributed system with many servers handling requests simultaneously, the system must answer a more difficult question:

> How many requests has this client made across the entire fleet in the last minute?

Each server only sees a **partial view** of the traffic.

This leads to several challenges:

- coordinating request counts across multiple servers
- avoiding centralized bottlenecks
- maintaining low latency
- scaling to very high request volumes

## Why Naive Solutions Fail

The most obvious solution is to increment a distributed counter for every request:


store.increment(clientId)


While simple, this approach quickly breaks down at scale.

For example:


100M requests per minute
→ 100M distributed datastore writes per minute


This can easily overwhelm most datastores and introduce significant request latency.

## Engineering Constraints

A practical distributed rate limiter must satisfy several constraints:

- extremely low request latency
- horizontal scalability
- minimal datastore pressure
- safe operation under heavy concurrency

In practice, achieving these goals requires **relaxing strict accuracy guarantees**.

Many large-scale systems adopt **approximate rate limiting strategies** that prioritize scalability over exact request counts.

## Project Goal

This project explores a design for a **distributed high-throughput rate limiter** capable of handling extremely high request volumes while minimizing datastore pressure.

The implementation focuses on:

- local in-memory aggregation
- asynchronous distributed updates
- sharded counters to avoid hot keys
- approximate counting guarantees