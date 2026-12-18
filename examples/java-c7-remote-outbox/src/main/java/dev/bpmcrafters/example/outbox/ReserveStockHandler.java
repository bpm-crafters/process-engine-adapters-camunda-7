package dev.bpmcrafters.example.outbox;

import com.gruelbox.transactionoutbox.TransactionOutbox;
import dev.bpmcrafters.processengineapi.CommonRestrictions;
import dev.bpmcrafters.processengineapi.springboot.lifecycle.TaskSubscriptionRegistrationEvent;
import dev.bpmcrafters.processengineapi.task.SubscribeForTaskCmd;
import dev.bpmcrafters.processengineapi.task.TaskInformation;
import dev.bpmcrafters.processengineapi.task.TaskType;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class ReserveStockHandler {

  private static final String TOPIC = "outbox-demo";

  private final StockReservationRepository stockReservations;
  private final PendingCompletions pendingCompletions;
  private final TransactionOutbox transactionOutbox;
  private final TransactionTemplate transactionTemplate;
  private final OutboxDemoProperties properties;

  public ReserveStockHandler(
    StockReservationRepository stockReservations,
    PendingCompletions pendingCompletions,
    TransactionOutbox transactionOutbox,
    PlatformTransactionManager transactionManager,
    OutboxDemoProperties properties
  ) {
    this.stockReservations = stockReservations;
    this.pendingCompletions = pendingCompletions;
    this.transactionOutbox = transactionOutbox;
    this.transactionTemplate = new TransactionTemplate(transactionManager);
    this.properties = properties;
  }

  @EventListener
  public void register(TaskSubscriptionRegistrationEvent event) {
    event.getTaskSubscriptionApi().subscribeForTask(new SubscribeForTaskCmd(
      CommonRestrictions.builder().build(),
      TaskType.EXTERNAL,
      TOPIC,
      null,
      (taskInformation, variables) -> handle(taskInformation),
      (TaskInformation taskInformation) -> { }
    )).join();
  }

  private void handle(TaskInformation taskInformation) {
    var taskId = taskInformation.getTaskId();
    pendingCompletions.find(taskId).ifPresentOrElse(
      transactionOutbox::processNow,
      () -> transactionTemplate.executeWithoutResult(status -> reserveStock(taskId))
    );
  }

  private void reserveStock(String taskId) {
    stockReservations.reserve(taskId);
    transactionOutbox.with()
      .uniqueRequestId(taskId)
      .schedule(CompletionSender.class)
      .complete(taskId, Map.of("reserved", true));
    if (properties.failAfterOutboxWrite()) {
      throw new IllegalStateException("Simulated failure after the outbox write for task " + taskId);
    }
  }
}
