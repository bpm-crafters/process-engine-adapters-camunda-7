package dev.bpmcrafters.example.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.bpmcrafters.processengineapi.process.StartProcessApi;
import dev.bpmcrafters.processengineapi.process.StartProcessByDefinitionCmd;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class OutboxCompletionITest {

  private static final Duration REDELIVERY_TIMEOUT = Duration.ofSeconds(60);
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final HttpClient HTTP = HttpClient.newHttpClient();

  @SuppressWarnings("resource")
  private static final GenericContainer<?> CAMUNDA = new GenericContainer<>("bpmcrafters/camunda-bpm-platform:run-7.24.0")
    .withCommand("./camunda.sh", "--rest")
    .withEnv("CAMUNDA_BPM_DEFAULT-SERIALIZATION-FORMAT", "application/json")
    .withExposedPorts(8080)
    .waitingFor(Wait.forHttp("/engine-rest/engine/").forPort(8080));

  static {
    CAMUNDA.start();
  }

  @Nested
  class HappyPath extends OutboxScenario {

    @Test
    void completesTaskOnceAndEmptiesOutbox() {
      var processInstanceId = startProcess();

      await().atMost(REDELIVERY_TIMEOUT).until(() -> processEnded(processInstanceId));

      var taskId = externalTaskId(processInstanceId);
      assertThat(stockReservations.countByTaskId(taskId)).isEqualTo(1);
      assertThat(pendingCompletions.countByTaskId(taskId)).isZero();
    }
  }

  @Nested
  @TestPropertySource(properties = "outbox-demo.fail-first-send=true")
  class SendFailsAfterCommit extends OutboxScenario {

    @Test
    void resendsStoredCompletionOnRedeliveryWithoutRunningBusinessLogicAgain() {
      var processInstanceId = startProcess();

      await().atMost(REDELIVERY_TIMEOUT).until(() -> processEnded(processInstanceId));

      var taskId = externalTaskId(processInstanceId);
      assertThat(stockReservations.countByTaskId(taskId)).isEqualTo(1);
      assertThat(pendingCompletions.countByTaskId(taskId)).isZero();
    }
  }

  @Nested
  @TestPropertySource(properties = "outbox-demo.fail-after-outbox-write=true")
  class RollbackAfterOutboxWrite extends OutboxScenario {

    @Test
    void rollsBackBusinessWriteAndOutboxAndReportsFailure() {
      var processInstanceId = startProcess();

      await().atMost(REDELIVERY_TIMEOUT).until(() -> externalTask(processInstanceId).hasNonNull("errorMessage"));

      var taskId = externalTask(processInstanceId).get("id").asText();
      assertThat(processEnded(processInstanceId)).isFalse();
      assertThat(stockReservations.countByTaskId(taskId)).isZero();
      assertThat(pendingCompletions.countByTaskId(taskId)).isZero();
    }
  }

  @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
  @DirtiesContext
  abstract static class OutboxScenario {

    @Autowired
    StartProcessApi startProcessApi;

    @Autowired
    StockReservationRepository stockReservations;

    @Autowired
    PendingCompletions pendingCompletions;

    @DynamicPropertySource
    static void camundaProperties(DynamicPropertyRegistry registry) {
      registry.add("feign.client.config.default.url", OutboxCompletionITest::engineRestUrl);
    }

    @AfterEach
    void deleteRunningProcessInstances() {
      get("process-instance?processDefinitionKey=outbox-process")
        .forEach(processInstance -> delete("process-instance/" + processInstance.get("id").asText()));
    }

    String startProcess() {
      return startProcessApi.startProcess(new StartProcessByDefinitionCmd("outbox-process", Map.of())).join().getInstanceId();
    }
  }

  private static boolean processEnded(String processInstanceId) {
    return "COMPLETED".equals(get("history/process-instance/" + processInstanceId).get("state").asText());
  }

  private static String externalTaskId(String processInstanceId) {
    return get("history/external-task-log?creationLog=true&processInstanceId=" + processInstanceId).get(0).get("externalTaskId").asText();
  }

  private static JsonNode externalTask(String processInstanceId) {
    return get("external-task?processInstanceId=" + processInstanceId).get(0);
  }

  private static JsonNode get(String path) {
    var request = HttpRequest.newBuilder(URI.create(engineRestUrl() + path)).GET().build();
    try {
      return JSON.readTree(HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body());
    } catch (IOException | InterruptedException failure) {
      throw new IllegalStateException("Camunda REST call failed: " + path, failure);
    }
  }

  private static void delete(String path) {
    var request = HttpRequest.newBuilder(URI.create(engineRestUrl() + path)).DELETE().build();
    try {
      HTTP.send(request, HttpResponse.BodyHandlers.discarding());
    } catch (IOException | InterruptedException failure) {
      throw new IllegalStateException("Camunda REST call failed: " + path, failure);
    }
  }

  private static String engineRestUrl() {
    return "http://localhost:" + CAMUNDA.getMappedPort(8080) + "/engine-rest/";
  }
}
