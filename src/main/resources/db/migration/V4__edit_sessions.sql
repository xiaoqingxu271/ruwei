CREATE TABLE edit_sessions (
  id CHAR(36) NOT NULL,
  user_id CHAR(36) NOT NULL,
  title VARCHAR(200) NOT NULL,
  original_asset_id CHAR(36) NOT NULL,
  current_asset_id CHAR(36) NOT NULL,
  revision INT NOT NULL DEFAULT 1,
  history_seq INT NOT NULL DEFAULT 1,
  document JSON NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_edit_sessions_user_updated (user_id, updated_at),
  CONSTRAINT fk_edit_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_edit_sessions_original FOREIGN KEY (original_asset_id) REFERENCES assets (id),
  CONSTRAINT fk_edit_sessions_current FOREIGN KEY (current_asset_id) REFERENCES assets (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE session_assets (
  id CHAR(36) NOT NULL,
  session_id CHAR(36) NOT NULL,
  asset_id CHAR(36) NOT NULL,
  position INT NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY ux_session_assets_pair (session_id, asset_id),
  KEY ix_session_assets_order (session_id, position),
  CONSTRAINT fk_session_assets_session FOREIGN KEY (session_id) REFERENCES edit_sessions (id) ON DELETE CASCADE,
  CONSTRAINT fk_session_assets_asset FOREIGN KEY (asset_id) REFERENCES assets (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE edit_history (
  id CHAR(36) NOT NULL,
  session_id CHAR(36) NOT NULL,
  seq INT NOT NULL,
  action VARCHAR(48) NOT NULL,
  params JSON NOT NULL,
  result JSON NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY ux_edit_history_seq (session_id, seq),
  KEY ix_edit_history_session (session_id, seq),
  CONSTRAINT fk_edit_history_session FOREIGN KEY (session_id) REFERENCES edit_sessions (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
