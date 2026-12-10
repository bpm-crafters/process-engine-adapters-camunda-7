package dev.bpmcrafters.example.outbox;

import java.util.Map;

public record PendingCompletion(
  String taskId,
  Outcome outcome,
  Map<String, Object> variables,
  String errorCode,
  String errorMessage
) {

  public enum Outcome {
    COMPLETE,
    BPMN_ERROR
  }

  public static PendingCompletion complete(String taskId, Map<String, Object> variables) {
    return new PendingCompletion(taskId, Outcome.COMPLETE, variables, null, null);
  }
}
