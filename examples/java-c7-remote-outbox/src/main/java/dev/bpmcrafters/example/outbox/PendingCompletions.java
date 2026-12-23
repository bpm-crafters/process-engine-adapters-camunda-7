package dev.bpmcrafters.example.outbox;

import com.gruelbox.transactionoutbox.Invocation;
import com.gruelbox.transactionoutbox.InvocationSerializer;
import com.gruelbox.transactionoutbox.TransactionOutboxEntry;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PendingCompletions {

  private final JdbcTemplate jdbcTemplate;
  private final InvocationSerializer invocationSerializer;

  public PendingCompletions(JdbcTemplate jdbcTemplate, InvocationSerializer invocationSerializer) {
    this.jdbcTemplate = jdbcTemplate;
    this.invocationSerializer = invocationSerializer;
  }

  public Optional<TransactionOutboxEntry> find(String taskId) {
    return jdbcTemplate.query(
      "SELECT id, uniqueRequestId, invocation, lastAttemptTime, nextAttemptTime, attempts, blocked, version"
        + " FROM TXNO_OUTBOX WHERE uniqueRequestId = ? AND processed = FALSE",
      (row, rowNumber) -> toEntry(row),
      taskId
    ).stream().findFirst();
  }

  public int countByTaskId(String taskId) {
    return jdbcTemplate.queryForObject(
      "SELECT COUNT(*) FROM TXNO_OUTBOX WHERE uniqueRequestId = ? AND processed = FALSE", Integer.class, taskId
    );
  }

  private TransactionOutboxEntry toEntry(ResultSet row) throws SQLException {
    return TransactionOutboxEntry.builder()
      .id(row.getString("id"))
      .uniqueRequestId(row.getString("uniqueRequestId"))
      .invocation(deserialize(row.getString("invocation")))
      .lastAttemptTime(toInstant(row.getTimestamp("lastAttemptTime")))
      .nextAttemptTime(toInstant(row.getTimestamp("nextAttemptTime")))
      .attempts(row.getInt("attempts"))
      .blocked(row.getBoolean("blocked"))
      .version(row.getInt("version"))
      .build();
  }

  private Invocation deserialize(String invocation) {
    try {
      return invocationSerializer.deserializeInvocation(new StringReader(invocation));
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }

  private static Instant toInstant(Timestamp timestamp) {
    return timestamp == null ? null : timestamp.toInstant();
  }
}
