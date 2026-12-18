package dev.bpmcrafters.example.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.bpmcrafters.processengineapi.process.StartProcessApi;
import dev.bpmcrafters.processengineapi.process.StartProcessByDefinitionCmd;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class OutboxCompletionITest {

  private static final Duration REDELIVERY_TIMEOUT = Duration.ofSeconds(60);

  @Container
  static final GenericContainer<?> camunda = new GenericContainer<>("bpmcrafters/camunda-bpm-platform:run-7.24.0")
    .withCommand("./camunda.sh", "--rest")
    .withEnv("CAMUNDA_BPM_DEFAULT-SERIALIZATION-FORMAT", "application/json")
    .withExposedPorts(8080)
    .waitingFor(Wait.forHttp("/engine-rest/engine/").forPort(8080));

  @DynamicPropertySource
  static void camundaProperties(DynamicPropertyRegistry registry) {
    registry.add("feign.client.config.default.url", OutboxCompletionITest::engineRestUrl);
    registry.add("server.port", () -> "0");
  }

  private static String engineRestUrl() {
    return "http://localhost:" + camunda.getMappedPort(8080) + "/engine-rest";
  }

  @Nested
  @SpringBootTest(classes = OutboxExampleApplication.class)
  @DirtiesContext
  class HappyPath extends Scenario {

    @Test
    void completesTaskOnceAndEmptiesOutbox() {
      var processInstanceId = startProcess();

      await().atMost(REDELIVERY_TIMEOUT).until(() -> processEnded(processInstanceId));
      var taskId = externalTaskId(processInstanceId);

      assertThat(stockReservations(taskId)).isEqualTo(1);
      await().atMost(REDELIVERY_TIMEOUT).until(() -> outboxRecords(taskId) == 0);
    }
  }

  @Nested
  @SpringBootTest(classes = OutboxExampleApplication.class)
  @TestPropertySource(properties = "outbox-demo.fail-first-send=true")
  @DirtiesContext
  class SendFailsAfterCommit extends Scenario {

    @Test
    void resendsPendingCompletionWithoutRunningBusinessLogicAgain() {
      var processInstanceId = startProcess();

      await().atMost(REDELIVERY_TIMEOUT).until(() -> processEnded(processInstanceId));
      var taskId = externalTaskId(processInstanceId);

      assertThat(stockReservations(taskId)).isEqualTo(1);
      await().atMost(REDELIVERY_TIMEOUT).until(() -> outboxRecords(taskId) == 0);
    }
  }

  @Nested
  @SpringBootTest(classes = OutboxExampleApplication.class)
  @TestPropertySource(properties = "outbox-demo.fail-after-outbox-write=true")
  @DirtiesContext
  class RollbackAfterOutboxWrite extends Scenario {

    @Test
    void sendsNoCompletionAndFailsTask() {
      var processInstanceId = startProcess();

      await().atMost(REDELIVERY_TIMEOUT).until(() -> externalTaskErrorMessage(processInstanceId) != null);
      var taskId = externalTaskId(processInstanceId);

      assertThat(processEnded(processInstanceId)).isFalse();
      assertThat(stockReservations(taskId)).isZero();
      assertThat(outboxRecords(taskId)).isZero();
    }
  }

  abstract static class Scenario {

    @Autowired
    StartProcessApi startProcessApi;

    @Autowired
    JdbcTemplate jdbcTemplate;

    final RestClient engineRest = RestClient.create(engineRestUrl());

    String startProcess() {
      return startProcessApi
        .startProcess(new StartProcessByDefinitionCmd(OutboxExampleApplication.PROCESS_KEY, Map.of()))
        .join()
        .getInstanceId();
    }

    boolean processEnded(String processInstanceId) {
      var instance = engineRest.get()
        .uri("/history/process-instance/{id}", processInstanceId)
        .retrieve()
        .body(new ParameterizedTypeReference<Map<String, Object>>() { });
      return "COMPLETED".equals(instance.get("state"));
    }

    String externalTaskId(String processInstanceId) {
      var logs = engineRest.get()
        .uri("/history/external-task-log?processInstanceId={id}", processInstanceId)
        .retrieve()
        .body(new ParameterizedTypeReference<List<Map<String, Object>>>() { });
      return (String) logs.getFirst().get("externalTaskId");
    }

    Object externalTaskErrorMessage(String processInstanceId) {
      var tasks = engineRest.get()
        .uri("/external-task?processInstanceId={id}", processInstanceId)
        .retrieve()
        .body(new ParameterizedTypeReference<List<Map<String, Object>>>() { });
      return tasks.isEmpty() ? null : tasks.getFirst().get("errorMessage");
    }

    int stockReservations(String taskId) {
      return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_reservation WHERE task_id = ?", Integer.class, taskId);
    }

    int outboxRecords(String taskId) {
      return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM outbox_record WHERE record_key = ?", Integer.class, taskId);
    }
  }
}
