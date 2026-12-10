package dev.bpmcrafters.example.outbox;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StockReservationRepository {

  private final JdbcTemplate jdbcTemplate;

  public StockReservationRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public void reserve(String taskId) {
    jdbcTemplate.update(
      "INSERT INTO stock_reservation (id, task_id, reserved_at) VALUES (?, ?, CURRENT_TIMESTAMP)",
      UUID.randomUUID().toString(), taskId
    );
  }

  public int countByTaskId(String taskId) {
    return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_reservation WHERE task_id = ?", Integer.class, taskId);
  }
}
