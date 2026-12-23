CREATE TABLE IF NOT EXISTS stock_reservation (
  id          VARCHAR(36) PRIMARY KEY,
  task_id     VARCHAR(64) NOT NULL,
  reserved_at TIMESTAMP   NOT NULL
);
