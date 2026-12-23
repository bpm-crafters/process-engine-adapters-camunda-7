package dev.bpmcrafters.example.outbox;

import dev.bpmcrafters.processengineapi.Empty;
import dev.bpmcrafters.processengineapi.adapter.c7.common.task.ExternalTaskNotFoundException;
import dev.bpmcrafters.processengineapi.task.CompleteTaskByErrorCmd;
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import io.namastack.outbox.annotation.OutboxFallbackHandler;
import io.namastack.outbox.annotation.OutboxHandler;
import io.namastack.outbox.handler.OutboxFailureContext;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class CompletionSender {

  private static final Logger log = LoggerFactory.getLogger(CompletionSender.class);

  private final ServiceTaskCompletionApi completionApi;
  private final OutboxDemoProperties properties;
  private final Set<String> taskIdsWithFailedFirstSend = ConcurrentHashMap.newKeySet();

  public CompletionSender(ServiceTaskCompletionApi completionApi, OutboxDemoProperties properties) {
    this.completionApi = completionApi;
    this.properties = properties;
  }

  @OutboxHandler
  public void send(PendingCompletion completion) {
    var taskId = completion.taskId();
    if (properties.failFirstSend() && taskIdsWithFailedFirstSend.add(taskId)) {
      throw new IllegalStateException("Injected failure on first send for task " + taskId);
    }
    try {
      sendToEngine(completion).join();
      log.info("Sent {} for task {}.", completion.outcome(), taskId);
    } catch (CompletionException e) {
      if (!ExternalTaskNotFoundException.Companion.matches(e, taskId)) {
        throw e;
      }
      log.info("Task {} no longer exists, completion counts as done.", taskId);
    }
  }

  @OutboxFallbackHandler
  public void giveUp(PendingCompletion completion, OutboxFailureContext context) {
    log.error(
      "Giving up sending {} for task {} after {} attempts.",
      completion.outcome(), completion.taskId(), context.getFailureCount(), context.getLastFailure()
    );
  }

  private CompletableFuture<Empty> sendToEngine(PendingCompletion completion) {
    return switch (completion.outcome()) {
      case COMPLETE -> completionApi.completeTask(new CompleteTaskCmd(completion.taskId(), completion::variables));
      case BPMN_ERROR -> completionApi.completeTaskByError(new CompleteTaskByErrorCmd(
        completion.taskId(), completion.errorCode(), completion.errorMessage(), completion::variables
      ));
    };
  }
}
