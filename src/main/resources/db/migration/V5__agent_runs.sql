CREATE TABLE agent_runs (
  id CHAR(36) NOT NULL,
  user_id CHAR(36) NOT NULL,
  session_id CHAR(36) NOT NULL,
  revision INT NOT NULL,
  goal TEXT NOT NULL,
  reply TEXT NOT NULL,
  plan JSON NOT NULL,
  status VARCHAR(16) NOT NULL,
  error TEXT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_agent_runs_session_created (session_id, created_at),
  CONSTRAINT fk_agent_runs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_agent_runs_session FOREIGN KEY (session_id) REFERENCES edit_sessions (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
