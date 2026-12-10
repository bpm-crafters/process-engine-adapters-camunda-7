package dev.bpmcrafters.example.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.bpmcrafters.processengineapi.process.StartProcessApi;
import dev.bpmcrafters.processengineapi.process.StartProcessByDefinitionCmd;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.NONE,
  properties = "dev.bpm-crafters.process-api.adapter.c7remote.service-tasks.schedule-delivery-fixed-rate=1s"
)
class OutboxCompletionITest {

  private static final Duration LONGER_THAN_LOCK_EXPIRY = Duration.ofSeconds(60);

  @Container
  static final GenericContainer<?> camunda = new GenericContainer<>("bpmcrafters/camunda-bpm-platform:run-7.24.0")
    .withExposedPorts(8080)
    .withCommand("./camunda.sh", "--rest")
    .waitingFor(Wait.forHttp("/engine-rest/engine").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(3)));

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @Autowired
  private StartProcessApi startProcessApi;
  @Autowired
  private JdbcTemplate jdbcTemplate;
  @Autowired
  private OutboxDemoProperties properties;

  @DynamicPropertySource
  static void camundaRestUrl(DynamicPropertyRegistry registry) {
    registry.add("feign.client.config.default.url", OutboxCompletionITest::engineRestUrl);
  }

  @BeforeEach
  @AfterEach
  void resetState() {
    properties.setFailFirstSend(false);
    properties.setFailAfterOutboxWrite(false);
    jdbcTemplate.update("delete from stock_reservation");
    jdbcTemplate.update("delete from task_completion_outbox");
  }

  @Test
  void completesProcessWithOneReservationAndEmptyOutbox() {
    var processInstanceId = startOutboxProcess();

    await().atMost(Duration.ofSeconds(30)).until(() -> isCompleted(processInstanceId));

    assertThat(stockReservationCount()).isEqualTo(1);
    assertThat(outboxCount()).isZero();
  }

  @Test
  void resendsPendingCompletionOnRedeliveryWithoutRunningBusinessLogicAgain() {
    properties.setFailFirstSend(true);

    var processInstanceId = startOutboxProcess();

    await().atMost(Duration.ofSeconds(20)).until(() -> outboxCount() == 1);
    assertThat(isCompleted(processInstanceId)).isFalse();
    await().atMost(LONGER_THAN_LOCK_EXPIRY).until(() -> isCompleted(processInstanceId));

    assertThat(stockReservationCount()).isEqualTo(1);
    assertThat(outboxCount()).isZero();
  }

  @Test
  void rollsBackReservationAndOutboxWhenHandlerFailsAfterOutboxWrite() {
    properties.setFailAfterOutboxWrite(true);

    var processInstanceId = startOutboxProcess();

    await().atMost(Duration.ofSeconds(30)).until(() -> externalTasks(processInstanceId).contains("Simulated failure after outbox write"));

    assertThat(isCompleted(processInstanceId)).isFalse();
    assertThat(stockReservationCount()).isZero();
    assertThat(outboxCount()).isZero();
    deleteProcessInstance(processInstanceId);
  }

  private String startOutboxProcess() {
    return startProcessApi.startProcess(new StartProcessByDefinitionCmd("outbox-process", Map.of())).join().getInstanceId();
  }

  private boolean isCompleted(String processInstanceId) {
    return get("history/process-instance/" + processInstanceId).contains("\"state\":\"COMPLETED\"");
  }

  private String externalTasks(String processInstanceId) {
    return get("external-task?processInstanceId=" + processInstanceId);
  }

  private int stockReservationCount() {
    return jdbcTemplate.queryForObject("select count(*) from stock_reservation", Integer.class);
  }

  private int outboxCount() {
    return jdbcTemplate.queryForObject("select count(*) from task_completion_outbox", Integer.class);
  }

  private String get(String path) {
    return send(HttpRequest.newBuilder(URI.create(engineRestUrl() + path)).GET().build());
  }

  private void deleteProcessInstance(String processInstanceId) {
    send(HttpRequest.newBuilder(URI.create(engineRestUrl() + "process-instance/" + processInstanceId)).DELETE().build());
  }

  private String send(HttpRequest request) {
    try {
      return httpClient.send(request, HttpResponse.BodyHandlers.ofString()).body();
    } catch (Exception failure) {
      throw new IllegalStateException(failure);
    }
  }

  private static String engineRestUrl() {
    return "http://" + camunda.getHost() + ":" + camunda.getMappedPort(8080) + "/engine-rest/";
  }
}
