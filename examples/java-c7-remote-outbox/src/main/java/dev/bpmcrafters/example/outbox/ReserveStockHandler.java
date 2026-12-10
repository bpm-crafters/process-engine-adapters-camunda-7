package dev.bpmcrafters.example.outbox;

import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.springboot.lifecycle.TaskSubscriptionRegistrationEvent;
import dev.bpmcrafters.processengineapi.task.FailTaskCmd;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.SubscribeForTaskCmd;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.TaskType;
import io.namastack.outbox.Outbox;
import io.namastack.outbox.OutboxRecord;
import io.namastack.outbox.OutboxRecordRepository;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class ReserveStockHandler {

  private static final Logger log = LoggerFactory.getLogger(ReserveStockHandler.class);
  private static final String TOPIC = "outbox-demo";

  private final StockReservationRepository stockReservations;
  private final Outbox outbox;
  private final OutboxRecordRepository outboxRecords;
  private final CompletionSender completionSender;
  private final ServiceTaskCompletionApi completionApi;
  private final OutboxDemoProperties properties;
  private final TransactionTemplate transactionTemplate;

  public ReserveStockHandler(
    StockReservationRepository stockReservations,
    Outbox outbox,
    OutboxRecordRepository outboxRecords,
    CompletionSender completionSender,
    ServiceTaskCompletionApi completionApi,
    OutboxDemoProperties properties,
    TransactionTemplate transactionTemplate
  ) {
    this.stockReservations = stockReservations;
    this.outbox = outbox;
    this.outboxRecords = outboxRecords;
    this.completionSender = completionSender;
    this.completionApi = completionApi;
    this.properties = properties;
    this.transactionTemplate = transactionTemplate;
  }

  @EventListener
  public void subscribe(TaskSubscriptionRegistrationEvent event) {
    event.getTaskSubscriptionApi().subscribeForTask(new SubscribeForTaskCmd(
      CommonRestrictions.builder().build(),
      TaskType.EXTERNAL,
      TOPIC,
      null,
      (taskInfo, variables) -> handle(taskInfo),
      (TaskInformation taskInfo) -> { }
    )).join();
  }

  private void handle(TaskInformation taskInfo) {
    var taskId = taskInfo.getTaskId();
    var pendingCompletion = findPendingCompletion(taskId);
    if (pendingCompletion.isPresent()) {
      log.info("Task {} delivered again, resending pending completion.", taskId);
      completionSender.send(pendingCompletion.get());
      return;
    }
    try {
      transactionTemplate.executeWithoutResult(status -> reserveStock(taskId));
    } catch (RuntimeException e) {
      log.info("Reserving stock for task {} failed, failing task: {}", taskId, e.getMessage());
      completionApi.failTask(new FailTaskCmd(taskId, e.getMessage(), null, decrementedRetries(taskInfo), null)).join();
    }
  }

  private void reserveStock(String taskId) {
    stockReservations.reserve(taskId);
    outbox.schedule(PendingCompletion.complete(taskId, Map.of("reserved", true)), taskId);
    if (properties.failAfterOutboxWrite()) {
      throw new IllegalStateException("Injected failure after outbox write for task " + taskId);
    }
  }

  private Optional<PendingCompletion> findPendingCompletion(String taskId) {
    return outboxRecords.findIncompleteRecordsByRecordKey(taskId).stream()
      .map(OutboxRecord::getPayload)
      .filter(PendingCompletion.class::isInstance)
      .map(PendingCompletion.class::cast)
      .findFirst();
  }

  private static Integer decrementedRetries(TaskInformation taskInfo) {
    return Optional.ofNullable(taskInfo.getMetaValueAsInt(TaskInformation.RETRIES)).map(retries -> retries - 1).orElse(null);
  }
}
