package dev.bpmcrafters.example.outbox;

import java.util.Optional;

public interface ServiceTaskCompletionOutbox {

  void save(PendingCompletion completion);

  Optional<PendingCompletion> find(String taskId);

  void remove(String taskId);
}
