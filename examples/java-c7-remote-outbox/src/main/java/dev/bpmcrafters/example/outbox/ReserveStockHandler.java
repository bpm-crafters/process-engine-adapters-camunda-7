package dev.bpmcrafters.example.outbox;

import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.springboot.lifecycle.TaskSubscriptionRegistrationEvent;
import dev.bpmcrafters.processengineapi.task.FailTaskCmd;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import dev.bpmcrafters.processengineapi.task.SubscribeForTaskCmd;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.TaskType;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class ReserveStockHandler {

  public static final String TOPIC = "outbox-demo";

  private static final Logger log = LoggerFactory.getLogger(ReserveStockHandler.class);

  private final StockReservationRepository stockReservationRepository;
  private final ServiceTaskCompletionOutbox outbox;
  private final CompletionSender completionSender;
  private final ServiceTaskCompletionApi serviceTaskCompletionApi;
  private final TransactionTemplate transactionTemplate;
  private final OutboxDemoProperties properties;

  public ReserveStockHandler(
    StockReservationRepository stockReservationRepository,
    ServiceTaskCompletionOutbox outbox,
    CompletionSender completionSender,
    ServiceTaskCompletionApi serviceTaskCompletionApi,
    TransactionTemplate transactionTemplate,
    OutboxDemoProperties properties
  ) {
    this.stockReservationRepository = stockReservationRepository;
    this.outbox = outbox;
    this.completionSender = completionSender;
    this.serviceTaskCompletionApi = serviceTaskCompletionApi;
    this.transactionTemplate = transactionTemplate;
    this.properties = properties;
  }

  @EventListener
  public void subscribe(TaskSubscriptionRegistrationEvent event) {
    event.getTaskSubscriptionApi().subscribeForTask(new SubscribeForTaskCmd(
      CommonRestrictions.builder().build(),
      TaskType.EXTERNAL,
      TOPIC,
      null,
      (taskInfo, variables) -> handle(taskInfo),
      (TaskInformation taskInfo) -> {}
    )).join();
  }

  private void handle(TaskInformation taskInfo) {
    try {
      transactionTemplate.executeWithoutResult(status -> reserveStock(taskInfo.getTaskId()));
    } catch (RuntimeException failure) {
      log.warn("Reserving stock for task {} failed, transaction rolled back: {}", taskInfo.getTaskId(), failure.getMessage());
      serviceTaskCompletionApi.failTask(new FailTaskCmd(
        taskInfo.getTaskId(),
        failure.getMessage(),
        null,
        Optional.ofNullable(taskInfo.getMetaValueAsInt(TaskInformation.RETRIES)).map(retries -> retries - 1).orElse(null),
        null
      )).join();
    }
  }

  private void reserveStock(String taskId) {
    var pendingCompletion = outbox.find(taskId);
    if (pendingCompletion.isPresent()) {
      log.info("Task {} was redelivered with a pending completion, resending it.", taskId);
      sendAfterCommit(pendingCompletion.get());
      return;
    }
    stockReservationRepository.reserve(taskId);
    var completion = PendingCompletion.complete(taskId, Map.of("reserved", true));
    outbox.save(completion);
    if (properties.isFailAfterOutboxWrite()) {
      throw new IllegalStateException("Simulated failure after outbox write for task " + taskId);
    }
    sendAfterCommit(completion);
  }

  private void sendAfterCommit(PendingCompletion completion) {
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        completionSender.send(completion);
      }
    });
  }
}
