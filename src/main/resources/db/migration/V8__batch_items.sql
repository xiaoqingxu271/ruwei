CREATE TABLE batch_items
(
    id          CHAR(36)    NOT NULL,
    run_id      CHAR(36)    NOT NULL,
    asset_id    CHAR(36)    NOT NULL,
    position    INT         NOT NULL,
    status      VARCHAR(16) NOT NULL,
    error       TEXT        NULL,
    outputs     JSON        NULL,
    started_at  DATETIME(6) NULL,
    finished_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_batch_items_run_asset (run_id, asset_id),
    KEY ix_batch_items_run_position (run_id, position),
    CONSTRAINT fk_batch_items_run FOREIGN KEY (run_id) REFERENCES tool_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_batch_items_asset FOREIGN KEY (asset_id) REFERENCES assets (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
