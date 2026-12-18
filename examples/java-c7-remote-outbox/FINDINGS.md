# Findings: variant C, gruelbox transaction-outbox

Comparison prototype for [#121](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/issues/121). Not meant to be merged.

## Setup

- Base: copy of `examples/java-c7-remote-sb4` (Spring Boot 4.0.2, Feign via `c7-rest-client-spring-boot-starter-feign-4`, `spring-boot-jackson2`). Chosen in Step 0 because Namastack (variant B) has no Boot 3.5 release line; kept for all three variants.
- Added: `spring-boot-starter-jdbc`, `h2` (runtime), and `com.gruelbox:transactionoutbox-core`, `transactionoutbox-spring`, `transactionoutbox-jackson`, all `7.1.785` (latest, 2026-10-21).
- `transactionoutbox-jackson` is required: the default GSON serializer only accepts primitives, `String`, `java.time` types and explicitly registered classes, so the `Map<String, Object>` of completion variables cannot be stored without it.
- Wiring (`OutboxConfiguration`): `@Import({SpringTransactionManager.class, SpringInstantiator.class})`, `TransactionOutbox.builder()` with `DefaultPersistor.builder().dialect(Dialect.H2).serializer(JacksonInvocationSerializer...)`. `Persistor.forDialect(Dialect.H2)` cannot be used as written in the plan because it takes no serializer.
- Scheduling: `outbox.with().uniqueRequestId(taskId).schedule(CompletionSender.class).complete(taskId, variables)`; `@Scheduled(fixedDelay = 10s)` calls `outbox.flush()`.
- Tables the library brings: `TXNO_OUTBOX`, `TXNO_VERSION`, `TXNO_SEQUENCE`, created by its own migration manager (14 migrations run at bean creation, `initializeImmediately` default). Only `stock_reservation` is in `schema.sql`.
- Threads the library brings: one `ThreadPoolExecutor` (default `Submitter`, core 1, max = common pool parallelism, queue 16384) for post-commit sends, and one idle single-thread `ScheduledExecutorService` per outbox (used only for `delayForAtLeast`). The flush needs our own `@Scheduled` method.
- Defaults that matter: `attemptFrequency` 2 min, `blockAfterAttempts` 5, `retentionThreshold` 7 days (entries with a `uniqueRequestId` are kept as `processed = true` that long, for idempotency).

## Code size

`git diff --stat origin/develop` before this file: 13 files, 634 insertions (pom 87, Java main 294, resources 96, test 156, `examples/pom.xml` 1).

Outbox-specific code in `src/main` (beyond the shared skeleton):

| Part | Lines |
| --- | --- |
| `OutboxConfiguration` (serializer, outbox bean, scheduled flush) | 51 |
| `PendingCompletions` (redelivery lookup by task id, own SQL + entry rebuild) | 67 |
| `CompletionSender` (the class gruelbox invokes; part of the shared skeleton, but its shape is dictated by gruelbox: a Spring bean with a public, proxyable method) | 40 |
| `ReserveStockHandler`: the `schedule(...)` call and `processNow` on redelivery | ~6 |
| `pom.xml`: three gruelbox dependencies + version property | 16 |

Roughly 125 lines of Java for the outbox itself (configuration, lookup, handler lines), plus the 40-line sender.

## Redelivery lookup

- No public API: `TransactionOutbox` offers no query by `uniqueRequestId`, and `Persistor` only selects due batches. `PendingCompletions` queries `TXNO_OUTBOX` directly with `JdbcTemplate` (`WHERE uniqueRequestId = ? AND processed = FALSE`).
- To hand the entry back to gruelbox, it rebuilds a `TransactionOutboxEntry` (public Lombok builder), deserializes the `invocation` column with the same `InvocationSerializer` bean, and calls the public `outbox.processNow(entry)`. `processNow` locks the row by `id` + `version`, reloads the invocation from the row, invokes `CompletionSender` and marks the entry processed, all in one `REQUIRES_NEW` transaction.
- Robustness: depends on gruelbox's table and column names (`TXNO_OUTBOX`, `uniqueRequestId`, `processed`, `version`, ...), on the boolean literal of the database, and on `processNow` accepting an entry built outside the library. A schema migration in a later gruelbox release can break it silently. A race with a concurrent `flush()` is safe: the side with the stale `version` gets no lock and skips.
- `processNow` also works for blocked entries (the lock query does not filter `blocked`), so a redelivery revives an entry gruelbox already gave up on.
- Verified: in the fail-first-send run the second send ran on the adapter's worker pool (`pool-5`), not on gruelbox's submitter (`pool-3`), 10 s after the first attempt, i.e. through redelivery and `processNow`.

## Test results

`./mvnw -B -Pexamples -pl examples/java-c7-remote-outbox -am verify` with Docker (Testcontainers, `bpmcrafters/camunda-bpm-platform:run-7.24.0`): `OutboxCompletionITest` `Tests run: 3, Failures: 0, Errors: 0`, `BUILD SUCCESS`.

- Happy path: passed. Process `COMPLETED`, one `stock_reservation` row for the task, no unprocessed `TXNO_OUTBOX` entry. The entry itself stays in the table with `processed = true` for the 7-day retention, so "outbox empty" is asserted as "no pending entry for the task".
- Send fails after commit (`outbox-demo.fail-first-send=true`): passed. The post-commit send threw (`Temporarily failed to process entry ...`), gruelbox set `nextAttemptTime = now + 2 min`, the lock expired after 10 s, the task was redelivered, the handler found the pending entry and `processNow` completed the task. One `stock_reservation` row, no pending entry.
- Rollback (`outbox-demo.fail-after-outbox-write=true`): passed. The handler threw after `schedule(...)`; the transaction rolled back the business row and the outbox row, no post-commit hook ran, the adapter failed the task (`PROCESS-ENGINE-C7-REMOTE-033`), the external task carries an `errorMessage`, the process is still running.
- Each scenario has its own Spring context (`@Nested` + `@DirtiesContext`), and an `@AfterEach` deletes running `outbox-process` instances. Without that cleanup, the task left over from the rollback scenario was picked up by the next context's worker.

## Failure behaviour

- Camunda unreachable longer than the lock: the post-commit send fails, gruelbox retries every `attemptFrequency` (2 min default) through `flush()`; no redelivery happens while Camunda is down. After 5 failed attempts the entry is `blocked` and `flush()` ignores it; only `outbox.unblock(entryId)` or a redelivery of the task (our `processNow`) revives it. Once Camunda is back, whichever comes first (flush or redelivery after lock expiry) sends the stored completion; the business logic does not run again.
- During the send gruelbox holds a `SELECT ... FOR UPDATE` row lock and a DB connection in a `REQUIRES_NEW` transaction for the whole REST call (up to the Feign timeout).
- Task cancelled in the meantime: the send gets HTTP 404 "External task with id ... does not exist", the adapter throws `ExternalTaskNotFoundException`, `CompletionSender` treats it as done, the entry is marked processed. Checked with a task id that never existed (entry ended `processed = true`, attempts 0).
- `AlreadyScheduledException` inside the handler's transaction (checked on H2 with a throw-away probe test, not committed): entries with a `uniqueRequestId` are inserted immediately, not batched, so the unique index violation surfaces at the `schedule(...)` call as `AlreadyScheduledException` (cause `JdbcSQLIntegrityConstraintViolationException`).
  - Propagated, it rolls back the whole handler transaction including the business write (0 reservations), and the adapter fails the task.
  - Caught inside the transaction, H2 leaves the transaction usable (`rollbackOnly=false`) and commits the business write (2 reservations in the probe), so catching it is not a safe "already done" signal. On PostgreSQL the failed statement aborts the transaction anyway (not tested here).
  - It also fires for processed entries within the 7-day retention, so a completion for the same task id can never be scheduled twice. Our handler looks up `processed = FALSE` first and relies on Camunda not redelivering completed tasks.
- `failTask` stays direct (adapter `PullServiceTaskDelivery`), as planned.

## Compatibility

- Spring Boot 4 / Spring Framework 7: `transactionoutbox-spring` 7.x is built against `spring-tx/jdbc/context` 7.0.9 (provided). Boot 3 needs the 6.x line (`transactionoutbox-spring` 6.2.683, Spring 6.2.12); one artifact cannot serve Boot 3 and 4.
- `transactionoutbox-spring` 7.1.785 declares a compile dependency on `org.springframework.boot:spring-boot-jackson2:4.1.1`, although no class in the module uses it. With Boot 4.0.2 the `spring-boot-dependencies` BOM manages it to `4.0.2` (and our own `runtime` declaration sets the scope): `dependency:tree` shows `spring-boot-jackson2:4.0.2:runtime`. Without the BOM a Boot 4.0 app would get a Boot 4.1 module on the classpath.
- The BOM also manages other gruelbox transitive versions down: `jackson-databind` 2.20.2 (gruelbox: 2.22.3), `byte-buddy` 1.17.8 (1.18.15), `gson` 2.13.2 (2.14.0), `spring-tx` 7.0.3 (7.0.9). All tests pass with these.
- Jackson: `transactionoutbox-jackson` is Jackson 2 only (`com.fasterxml.jackson`); there is no Jackson 3 module. On a Jackson-3-only Boot 4 app it brings Jackson 2 back. Its serializer enables default typing for all non-final types (its own Javadoc warns about deserialization of untrusted data).
- Java: library bytecode is Java 17; the example compiles to 21.
- Databases: gruelbox ships dialects for MySQL 5/8, PostgreSQL 9+, Oracle, H2 and MS SQL Server; the redelivery lookup's SQL is ours and must follow the dialect (boolean literals differ on Oracle and MS SQL Server).

## Surprises and open questions

- Entries with `uniqueRequestId` are not deleted on success but kept as `processed = true` for `retentionThreshold` (7 days); a short threshold weakens the duplicate protection, a long one grows the table.
- The send runs inside a gruelbox transaction with a row lock, so a slow Camunda keeps DB connections busy.
- `Map.of(...)` as variables survived the Jackson default-typing round trip (`ImmutableCollections$Map1`); other immutable or custom value types were not tested.
- The default `attemptFrequency` (2 min) is longer than the 10 s lock, so redelivery, not the flush, did the retry in the test. With `attemptFrequency` below the lock time the flush would retry first and the lookup path would rarely run.
- Open: model BPMN_ERROR as a second sender method (gruelbox records the outcome as the invoked method) or one method with an outcome argument?
- Open: is `processNow` with a self-built entry acceptable, or should gruelbox get a "find by uniqueRequestId" API upstream?
