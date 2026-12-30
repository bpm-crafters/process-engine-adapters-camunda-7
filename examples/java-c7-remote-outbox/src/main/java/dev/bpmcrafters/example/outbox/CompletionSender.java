package dev.bpmcrafters.example.outbox;

import dev.bpmcrafters.processengineapi.adapter.c7.common.task.ExternalTaskNotFoundException;
import dev.bpmcrafters.processengineapi.task.CompleteTaskCmd;
import dev.bpmcrafters.processengineapi.task.ServiceTaskCompletionApi;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class CompletionSender {

  private final ServiceTaskCompletionApi serviceTaskCompletionApi;
  private final OutboxDemoProperties properties;
  private final Set<String> taskIdsWithFailedFirstSend = ConcurrentHashMap.newKeySet();

  public CompletionSender(ServiceTaskCompletionApi serviceTaskCompletionApi, OutboxDemoProperties properties) {
    this.serviceTaskCompletionApi = serviceTaskCompletionApi;
    this.properties = properties;
  }

  public void complete(String taskId, Map<String, Object> variables) {
    failFirstSendIfConfigured(taskId);
    try {
      serviceTaskCompletionApi.completeTask(new CompleteTaskCmd(taskId, () -> variables)).join();
    } catch (CompletionException failure) {
      if (!ExternalTaskNotFoundException.Companion.matches(failure, taskId)) {
        throw failure;
      }
    }
  }

  private void failFirstSendIfConfigured(String taskId) {
    if (properties.failFirstSend() && taskIdsWithFailedFirstSend.add(taskId)) {
      throw new IllegalStateException("Simulated failure of the first completion send for task " + taskId);
    }
  }
}
