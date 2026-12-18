package dev.bpmcrafters.example.outbox;

import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class JdbcServiceTaskCompletionOutbox implements ServiceTaskCompletionOutbox {

  private static final TypeReference<Map<String, Object>> VARIABLES_TYPE = new TypeReference<>() {};

  private final JdbcTemplate jdbcTemplate;
  private final JsonMapper jsonMapper;

  public JdbcServiceTaskCompletionOutbox(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
    this.jdbcTemplate = jdbcTemplate;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public void save(PendingCompletion completion) {
    jdbcTemplate.update(
      "insert into task_completion_outbox (task_id, outcome, variables, error_code, error_message, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
      completion.taskId(),
      completion.outcome().name(),
      jsonMapper.writeValueAsString(completion.variables()),
      completion.errorCode(),
      completion.errorMessage()
    );
  }

  @Override
  public Optional<PendingCompletion> find(String taskId) {
    return jdbcTemplate.query(
      "select task_id, outcome, variables, error_code, error_message from task_completion_outbox where task_id = ?",
      pendingCompletionMapper(),
      taskId
    ).stream().findFirst();
  }

  // Called from afterCommit, where the committed transaction's connection is still bound; a new transaction makes the delete durable.
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void remove(String taskId) {
    jdbcTemplate.update("delete from task_completion_outbox where task_id = ?", taskId);
  }

  private RowMapper<PendingCompletion> pendingCompletionMapper() {
    return (row, rowNumber) -> new PendingCompletion(
      row.getString("task_id"),
      PendingCompletion.Outcome.valueOf(row.getString("outcome")),
      jsonMapper.readValue(row.getString("variables"), VARIABLES_TYPE),
      row.getString("error_code"),
      row.getString("error_message")
    );
  }
}
