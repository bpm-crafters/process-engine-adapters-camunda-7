package dev.bpmcrafters.example.outbox;

import dev.bpmcrafters.processengineapi.Empty;
import dev.bpmcrafters.processengineapi.adapter.c7.common.task.ExternalTaskNotFoundException;
import dev.bpmcrafters.processengineapi.task.CompleteTaskByErrorCmd;
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class CompletionSender {

  private static final Logger log = LoggerFactory.getLogger(CompletionSender.class);

  private final ServiceTaskCompletionApi serviceTaskCompletionApi;
  private final ServiceTaskCompletionOutbox outbox;
  private final OutboxDemoProperties properties;
  private final Set<String> taskIdsWithFailedFirstSend = ConcurrentHashMap.newKeySet();

  public CompletionSender(ServiceTaskCompletionApi serviceTaskCompletionApi, ServiceTaskCompletionOutbox outbox, OutboxDemoProperties properties) {
    this.serviceTaskCompletionApi = serviceTaskCompletionApi;
    this.outbox = outbox;
    this.properties = properties;
  }

  public void send(PendingCompletion completion) {
    var taskId = completion.taskId();
    try {
      failFirstSendIfConfigured(taskId);
      sendToEngine(completion).join();
      log.info("Sent {} for task {}.", completion.outcome(), taskId);
    } catch (Exception failure) {
      if (!ExternalTaskNotFoundException.Companion.matches(failure, taskId)) {
        log.warn("Sending {} for task {} failed, keeping it for redelivery: {}", completion.outcome(), taskId, failure.getMessage());
        return;
      }
      log.info("Task {} no longer exists, dropping its pending completion.", taskId);
    }
    outbox.remove(taskId);
  }

  private CompletableFuture<Empty> sendToEngine(PendingCompletion completion) {
    return switch (completion.outcome()) {
      case COMPLETE -> serviceTaskCompletionApi.completeTask(new CompleteTaskCmd(completion.taskId(), completion::variables));
      case BPMN_ERROR -> serviceTaskCompletionApi.completeTaskByError(new CompleteTaskByErrorCmd(
        completion.taskId(), completion.errorCode(), completion.errorMessage(), completion::variables));
    };
  }

  private void failFirstSendIfConfigured(String taskId) {
    if (properties.isFailFirstSend() && taskIdsWithFailedFirstSend.add(taskId)) {
      throw new IllegalStateException("Simulated send failure for task " + taskId);
    }
  }
}
