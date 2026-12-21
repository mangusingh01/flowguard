# FlowGuard

A Java 21 and Spring Boot demo of a distributed token bucket. Each request to
`GET /api/products` costs one token. The default bucket starts with 10 tokens
and earns 2 per second, up to 10. This permits bursts and does not enforce a
strict rolling window.

## Run locally

Use Java 21, Maven 3.9 and Docker Compose. From the repository root run

```sh
docker compose up -d --wait redis
mvn -Dredis.test=true package
java -jar target/flowguard-0.1.0-SNAPSHOT.jar --server.address=127.0.0.1
```

In another terminal, send a burst with the same client ID.

```sh
for i in {1..15}; do
  curl -si -H 'X-Client-Id: alice' http://127.0.0.1:8080/api/products
  echo
done
```

A successful response includes the bucket capacity and remaining whole tokens.
When empty, the API returns HTTP 429 and a Retry-After delay rounded up to
whole seconds. Redis access failures return HTTP 503. Stop Java with Ctrl+C
and run `docker compose down` to remove the local Redis container.

## Why share the bucket?

Run `mvn test` without Docker to see the local reference implementation.
Two synchronized instances each grant two requests to the same client,
doubling the intended allowance. Synchronization only protects one instance.

Run `mvn -Dredis.test=true test` with Redis running to include the HTTP test.
It starts two Spring Boot servers on ephemeral loopback ports. Together they
must allow exactly five out of 30 requests within one second, reject the
rest and allow another after refill. The test requires the burst to finish
before a new token is available.

[RedisLimiter](src/main/java/dev/flowguard/RedisLimiter.java) calls
[bucket.lua](src/main/resources/bucket.lua) for each decision. Redis time
provides a common clock. The script refills the balance in thousandths of
a token, checks and spends one token atomically, then expires idle buckets
after a full refill interval. All replicas should use identical
[settings](src/main/resources/application.properties) and the same Redis instance.

## Scope

The client ID header is a demo input. Clients can change it to get a fresh
bucket. Derive identity from authenticated credentials before deploying.
Redis is local and standalone on port 16379. Losing its state resets allowances.
Only the sample products route is protected.

## How the filter chain works

Tomcat runs Spring Boot's registered servlet filters in order. The
[RateLimitFilter](src/main/java/dev/flowguard/RateLimitFilter.java) component
extends OncePerRequestFilter. Spring marks the current request while the filter
runs to avoid duplicate processing on a nested dispatch. By default it skips
async and error redispatches. Each new HTTP request gets its own check.

1. `shouldNotFilter` skips everything except GET and HEAD on `/api/products`.
2. `doFilterInternal` validates the client header and asks Redis for a decision.
   A missing or invalid ID returns 400. A Redis access error returns 503.
3. The filter sets the limit headers. On rejection it writes a JSON 429 with
   Retry-After and returns, so no controller runs.
4. On success `chain.doFilter` invokes the remaining filters and ultimately
   Spring MVC's DispatcherServlet. It routes the request to
   [ProductsController](src/main/java/dev/flowguard/ProductsController.java).
   The response returns through the chain in reverse order.

The filter writes its own errors because these checks run before MVC dispatch.
Only the limiter call is inside the Redis exception handler.

## Reproduce the test with separate JVMs

The Maven HTTP test runs two servers in one JVM. For separate processes use
Python 3 and Java 21 from the repository root with ports 18081 and 18082 free.

```sh
docker compose up -d --wait redis
mvn package
python3 scripts/two_servers.py
```

The script launches the same JAR twice, prints both process IDs, and checks
that alternating ports gives remaining counts of 4, 3, 2, 1, 0 and then a 429.
A fresh client sends 15 requests per port concurrently. Expect five successes
total and 25 rejections before the first refill. The split between servers
varies. The script verifies recovery after one second and stops both JVMs.
Logs are in `target/server-18081.log` and `target/server-18082.log`.
