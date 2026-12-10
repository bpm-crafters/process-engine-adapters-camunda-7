package dev.bpmcrafters.example.outbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StockReservationRepository {

  private final JdbcTemplate jdbcTemplate;

  public StockReservationRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public void reserve(String taskId) {
    jdbcTemplate.update("insert into stock_reservation (task_id, reserved_at) values (?, current_timestamp)", taskId);
  }
}
