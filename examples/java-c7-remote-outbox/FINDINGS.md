# Findings: variant B, Namastack Outbox

Comparison prototype for [#121](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/issues/121). Not meant to be merged.

## Setup

- Base: copy of `examples/java-c7-remote-sb4`, Spring Boot 4.0.2, Feign via `c7-rest-client-spring-boot-starter-feign-4`, `spring-boot-jackson2` for Feign's value mapper.
- Added: `io.namastack:namastack-outbox-starter-jdbc:1.11.1` (pulls `namastack-outbox-api`, `-core`, `-jdbc`, `-jackson`, `tools.jackson.core:jackson-databind` 3.0.4 and Kotlin stdlib/reflect 2.4.21), plus `spring-boot-starter-jdbc` and `h2` for the skeleton.
- Version choice (Step 0): Namastack 1.0 to 1.6 are built on Boot 4.0.x, 1.7 to 1.11.1 on Boot 4.1.x, 2.0.x on Boot 4.2. We tried 1.11.1 first, and it runs on Boot 4.0.2 without changes: the build and all three tests pass. The 1.6.0 fallback was not needed. Kotlin 2.4.21 matches the version the repository already manages, so Maven mediation changes nothing.
  Evidence: `spring-boot-dependencies` BOM in the POMs on https://repo1.maven.org/maven2/io/namastack/namastack-outbox-core/ (0.1.0: Boot 3.5.6, 0.2.0: Boot 3.5.7, 1.0.0 to 1.6.0: Boot 4.0.x, 1.7.0 to 1.11.1: Boot 4.1.x, 2.0.0: Boot 4.2.0). The README's support policy (https://www.namastack.io/docs/support-and-update-policy/) lists only 1.x and 2.x.
- Tables created by the library (auto schema init, `namastack.outbox.jdbc.schema-initialization.enabled`, default on): `outbox_record`, `outbox_instance` and `outbox_partition`, plus 9 indexes. Our own `schema.sql` holds only `stock_reservation`.
- Threads the library adds: the `outbox-proc-` executor (core 4, max 8), the `outbox-scheduler-` scheduler (1 thread, polling), the `outbox-heartbeat-` scheduler (1 thread, instance heartbeat and partition rebalancing). Each instance registers in `outbox_instance` and claims partitions in `outbox_partition`, even in a single-instance setup.
- Config used: fixed polling every 1 s, fixed retry delay 15 s, `max-retries: 5`, `delete-completed-records: true`.

## Code size

`git diff --stat origin/develop`: 12 files, 584 insertions (src/main Java 248 lines, application.yml 57, BPMN 44, schema.sql 6, pom 76, test 152, examples/pom.xml 1).

Outbox-specific part of src/main (the rest is the shared skeleton):
- `PendingCompletion` record: 18 lines.
- `CompletionSender`: `@OutboxHandler` on `send`, plus the `@OutboxFallbackHandler giveUp` method and its imports: about 12 lines. Sending, the not-found handling and the fault injection belong to the skeleton.
- `ReserveStockHandler`: `Outbox` and `OutboxRecordRepository` fields and constructor wiring, the `outbox.schedule(...)` call and the `findPendingCompletion` lookup: about 17 lines.
- `application.yml`: a 12-line `namastack.outbox` block. `pom.xml`: one dependency and one version property (6 lines).
- Total: about 47 lines of Java and 12 of YAML. No own outbox table, no SQL and no scheduler code.

## Redelivery lookup

We use the library's own interface, not our own SQL: `io.namastack.outbox.OutboxRecordRepository#findIncompleteRecordsByRecordKey(taskId)`. The JDBC starter registers it as a bean, and it returns `OutboxRecord<?>` whose payload is already deserialized to `PendingCompletion`.

How robust this is:
- The interface lives in `namastack-outbox-core`, not in the `namastack-outbox-api` module. It is a public Kotlin interface, but it is the library's persistence SPI, not its documented user API, and `Outbox` itself has no lookup method. A minor release could change it.
- Despite its name, it returns only records with status `NEW`. Records marked `FAILED` (fallback with disposition `FAIL`, or a fallback that throws) are not found.
- The record key is the task ID, so the lookup uses the `(record_key, created_at)` index. It goes through `JdbcClient.create(dataSource)` and therefore joins the caller's transaction if there is one.

## Test results

`./mvnw -Pexamples -pl examples/java-c7-remote-outbox -am verify` passes (BUILD SUCCESS). `OutboxCompletionITest` runs 3 tests with 0 failures in 56 s against Testcontainers `bpmcrafters/camunda-bpm-platform:run-7.24.0`. Each case runs in its own Spring context with its own H2 database.

- Happy path: passed. The Namastack poller sent the completion within about 1 s (`[outbox-proc-1] Sent COMPLETE for task e36c63e1...`). The process ended, there was 1 `stock_reservation` row, and the task's `outbox_record` row was gone.
- Send fails after commit (`fail-first-send`): passed, through the redelivery path. The first send from the poller failed, and the next library retry was 15 s away. After the 10 s lock expired, the adapter delivered the task again. The handler found the `NEW` record and sent it again without a business write: `[pool-5-thread-2] Task d5d2a3b3... delivered again, resending pending completion` and then `Sent COMPLETE`. Six seconds later the library's own retry got a 404 (`[outbox-proc-3] Task d5d2a3b3... no longer exists, completion counts as done.`) and the record was completed and deleted. Result: 1 `stock_reservation` row, an empty outbox and an ended process.
- Rollback (`fail-after-outbox-write`): passed. The transaction rolled back the reservation and the outbox record, and the handler called `failTask` directly: `Reserving stock for task d2d1237c... failed, failing task: Injected failure after outbox write`. The external task has an `errorMessage`, the process is still running, and there are 0 `stock_reservation` and 0 `outbox_record` rows for the task.

## Failure behaviour

Derived from the library source and configuration, not tested separately:
- Camunda unreachable for longer than the lock: the library retries the send every 15 s, up to 5 retries, so about 75 to 90 s in total. Redelivery cannot happen while Camunda is down. Once the retries are exhausted, the fallback logs an error. With the default disposition `COMPLETE` the record is then marked completed and deleted. When Camunda comes back, it delivers the task again, the lookup finds nothing, and the business logic runs a second time, which is a duplicate. The retry budget therefore has to cover the longest expected outage. Alternatively, use disposition `FAIL` and our own query that also matches `FAILED` records, because the repository method only returns `NEW`. With `stop-on-first-failure` (default on), a failing record blocks only later records with the same key, which here means the same task ID, so other tasks are not affected.
- Task cancelled in the meantime: Camunda answers 404. The adapter turns this into `ExternalTaskNotFoundException`, `CompletionSender` treats it as done, and the record completes. The same path ran for real in the fail-first-send case.
- The library resends a record until the handler returns, so the same completion can be sent twice: once on redelivery and once by its retry. This is harmless because the second send gets a 404.

## Compatibility

- Spring Boot 3: no supported line. Only the early pre-1.0 releases 0.1.0 and 0.2.0 were built on Boot 3.5. Spring Boot 4: 1.0 to 1.6 for Boot 4.0, 1.7 to 1.11 for Boot 4.1 (1.11.1 also runs on 4.0.2, see above), 2.x for Boot 4.2.
- Jackson: the payload serializer (`namastack-outbox-jackson`) uses Jackson 3 (`tools.jackson`) only. It works side by side with the Jackson 2 `ObjectMapper` that the Feign client needs. There is no Jackson 2 serializer, although a custom `OutboxPayloadSerializer` is possible.
- Java 17+ (the repository builds the examples with 21). The library is written in Kotlin and adds kotlin-stdlib and kotlin-reflect at runtime.
- Databases: bundled JDBC schemas for H2, PostgreSQL, MySQL, MariaDB, Oracle and SQL Server. Separate JPA and MongoDB starters exist.

## Surprises and open questions

- The lookup by key is only possible through the core SPI (`OutboxRecordRepository`), and it ignores `FAILED` records (see above). It would be worth asking upstream for a public "pending records by key" API.
- Processing is poll-only: `outbox.schedule` has no after-commit trigger, so even the happy path waits up to one poll interval (default 2 s, 1 s here).
- Retry timing has to be tuned against the lock time. With the library defaults (exponential, 2 s initial delay), the library's retry usually wins before the lock expires and the redelivery path is rarely taken. We chose a 15 s fixed delay so that redelivery is the main retry and the library is the backup. Which component should own the retry is open.
- A record stores the handler ID (class and method name). Renaming `CompletionSender.send` orphans pending records unless `@OutboxHandler(id = ...)` is set.
- Completed records stay in the table unless `delete-completed-records: true` is set.
- Each instance writes heartbeats and partition assignments to the database, which is more infrastructure than a completion outbox needs.
- Test observation: the rollback case's task (Camunda retries > 0) was picked up again later by the next test's context, which completed it there (`Task d2d1237c... delivered again`). The tests scope all assertions by task ID, so this does not affect the results.
