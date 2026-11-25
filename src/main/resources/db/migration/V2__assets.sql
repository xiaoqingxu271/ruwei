CREATE TABLE assets
(
    id           CHAR(36)     NOT NULL,
    user_id      CHAR(36)     NOT NULL,
    kind         VARCHAR(16)  NOT NULL,
    source       VARCHAR(16)  NOT NULL,
    storage_key  VARCHAR(255) NOT NULL,
    image_format VARCHAR(8)   NOT NULL,
    width        INT          NOT NULL,
    height       INT          NOT NULL,
    size_bytes   INT          NOT NULL,
    has_alpha    BIT(1)       NOT NULL,
    created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_assets_storage_key (storage_key),
    KEY ix_assets_user_id (user_id),
    CONSTRAINT fk_assets_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
