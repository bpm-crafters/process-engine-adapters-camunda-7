# Findings: variant A, self-made JDBC outbox

Comparison prototype for [#121](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/issues/121). Not meant to be merged.

## Setup

- Base: copy of `examples/java-c7-remote-sb4`, Spring Boot 4.0.2, Feign via `c7-rest-client-spring-boot-starter-feign-4`, `spring-boot-jackson2` (runtime, for Feign's value mapper). The fixture and springdoc were dropped.
- Added: `spring-boot-starter-jdbc` and `h2` (runtime), both managed by the Spring Boot BOM. No outbox library. Test only: `spring-boot-starter-test`, `testcontainers-junit-jupiter` (Testcontainers BOM 2.0.5), `awaitility`.
- In Spring Boot 4, `spring-boot-starter-jdbc` was enough. It brings `spring-boot-jdbc` with the DataSource, JdbcTemplate, transaction manager and `schema.sql` init. No `spring-boot-h2console` was needed.
- Extra table: `task_completion_outbox (task_id PK, outcome, variables JSON text, error_code, error_message, created_at)` in `schema.sql`, next to the shared `stock_reservation` table.
- Schedulers or threads: none. Sending runs synchronously in `afterCommit` on the adapter's worker thread. Lock expiry and redelivery are the retry.

Step 0 decision (shared by A, B, C):

- Base: `examples/java-c7-remote-sb4` (Spring Boot 4.0.2), because Namastack Outbox has no release line for Spring Boot 3.5, so a Boot 3 base would rule out variant B.
- Evidence (Maven Central POMs, checked 2026-12-10):
  - Namastack 0.1.0/0.2.0 -> Boot 3.5.x (early pre-1.0 releases only), 0.3.0/0.4.x -> Jackson 3, 1.0.0..1.6.0 -> Boot 4.0.x, 1.7.0..1.11.1 -> Boot 4.1.x, 2.0.0 -> Boot 4.2.0. From 0.3.0 on, every line needs Jackson 3. Java 17 bytecode.
  - gruelbox 7.1.785: Spring Framework 7 / Boot 4 (compile dep on `spring-boot-jackson2` 4.1.1). The 6.2.683 line targets Spring Framework 6.2 / Boot 3. `transactionoutbox-jackson` is Jackson 2 only. Java 17 bytecode.
  - The root POM's default `spring-boot.version` is 3.5.16, and `java-c7-remote-sb4` overrides it to 4.0.2.

## Code size

`git diff --stat origin/develop`: 15 files, 647 insertions (with this file excluded), all new except one line in `examples/pom.xml`.

Outbox code only (src/main), apart from the shared skeleton:

| File | Lines |
| --- | --- |
| `ServiceTaskCompletionOutbox.java` | 12 |
| `JdbcServiceTaskCompletionOutbox.java` | 63 |
| `PendingCompletion.java` | 21 |
| `task_completion_outbox` DDL in `schema.sql` | 8 |
| `ReserveStockHandler`: lookup, save, `sendAfterCommit` | ~20 |
| `CompletionSender`: `outbox.remove` after success / not found | ~3 |
| **Total** | **~127** |

Shared skeleton in src/main: `CompletionSender` (60), `ReserveStockHandler` (101, including the outbox lines above), `OutboxExampleApplication` (31), `OutboxDemoProperties` (26), `StockReservationRepository` (18), `application.yml` (45), `outbox-process.bpmn` (44). Test: 142 lines.

## Redelivery lookup

- Own query by primary key: `select ... from task_completion_outbox where task_id = ?`, through `ServiceTaskCompletionOutbox.find(taskId)`.
- It runs at the start of the handler's transaction. On a hit, the handler skips the business write and re-sends the stored completion after commit.
- Robust because we own the table. Only the current lock holder runs the handler, so there is no race on the row. The `task_id` primary key also rejects a second record for the same task.

## Test results

`./mvnw -Pexamples -pl examples/java-c7-remote-outbox -am verify`: BUILD SUCCESS. `OutboxCompletionITest` ran 3 tests with 0 failures in 39.5 s, including the container start of `bpmcrafters/camunda-bpm-platform:run-7.24.0`.

- **Happy path** (`completesProcessWithOneReservationAndEmptyOutbox`): passed in 1.0 s. The process ended, there was 1 `stock_reservation` row and the outbox was empty.
- **Send fails after commit** (`resendsPendingCompletionOnRedeliveryWithoutRunningBusinessLogicAgain`): passed in 10.9 s. The log shows the first send failing at 16:35:39.4 ("keeping it for redelivery"), then a redelivery after lock expiry at 16:35:49.7 ("redelivered with a pending completion, resending it") and a successful send. Afterwards there was exactly 1 reservation row, the outbox was empty and the process had ended.
- **Rollback** (`rollsBackReservationAndOutboxWhenHandlerFailsAfterOutboxWrite`): passed in 3.6 s. The transaction rolled back, and the handler called `failTask` directly. The external task carries the error message, the process did not end, and there were no reservation or outbox rows.

## Failure behaviour

Not covered by tests. Derived from the code and adapter behaviour:

- **Camunda unreachable for longer than the lock:** the send fails, is logged, and the record stays. There is no relay, so nothing retries until Camunda is back. Then fetch-and-lock redelivers the task, and the handler re-sends the stored completion without running the business logic again.
  - This works for any worker instance that shares the database.
  - If another worker holds the new lock, our late send is rejected (locked by a different worker). The record stays until that worker re-sends it on its delivery.
- **Task cancelled or deleted in the meantime:**
  - If a send runs after the cancellation, Camunda answers 404, the adapter raises `ExternalTaskNotFoundException`, and the sender removes the record.
  - If the send failed before the cancellation, the task is never redelivered, so the record stays forever. A cleanup job (age-based delete, or a check of whether the task still exists) would be needed. The prototype has none.

## Compatibility

- Spring Boot 3 and 4: plain `JdbcTemplate`, `TransactionTemplate` and `TransactionSynchronization` work on both. Only the Jackson import differs: the outbox uses the Jackson 3 `tools.jackson.databind.json.JsonMapper` bean from Boot 4. On Boot 3 the import changes to `com.fasterxml.jackson.databind.ObjectMapper`.
- Jackson 2 and 3: only the variables-to-JSON mapping touches Jackson; either works.
- Java: built with Java 21 (`examples` target), with no newer language features than records and switch expressions, so Java 17 would also work.
- Databases: portable SQL. The only H2-specific part is `generated by default as identity` and `clob` in the demo DDL, which have common equivalents (`text`/`jsonb` on PostgreSQL).

## Surprises and open questions

- **`afterCommit` runs while the committed transaction's connection is still bound.** A plain JdbcTemplate delete there would join a finished transaction. `remove` uses `REQUIRES_NEW` so the delete is durable.
- **Sending in `afterCommit` blocks the worker thread** until Camunda answers. A failed send must not throw, or the adapter would call `handleFailure` and release the lock early (with decremented retries).
- **Java ergonomics of the API:**
  - `ExternalTaskNotFoundException.matches` is a Kotlin companion function, so Java calls it as `ExternalTaskNotFoundException.Companion.matches(...)`.
  - `SubscribeForTaskCmd` has two 6-argument constructors (`TaskTerminationHandler` vs `Consumer<String>`), so a termination lambda needs an explicit parameter type.
- **The rollback case uses the fixture's retry rule** (`retries - 1`, otherwise the adapter's `FailureRetrySupplier`). The task is redelivered and fails again until retries run out. The test deletes the instance afterwards so it cannot leak into other cases.
- **Open questions:**
  - Should a pending completion expire?
  - Should the outbox live in the adapter, so `ServiceTaskCompletionApi` itself becomes transactional, instead of in every handler?
