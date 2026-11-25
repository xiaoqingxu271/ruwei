CREATE TABLE users
(
    id            CHAR(36)     NOT NULL,
    username      VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    password_hash VARCHAR(128) NOT NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
