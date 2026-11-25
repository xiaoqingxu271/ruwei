-- MySQL 8.0 初始化脚本（项目初始化 + 用户模块）
-- 用法（需要 root 权限）：
--   mysql -u root -p < docs/sql/init.sql
-- 或在 MySQL Workbench / Navicat 中打开执行。
--
-- 说明：
--   1. 只创建库、账号和授权，不删除任何已有数据。
--   2. 应用账号：retouch / retouch_dev（仅本地开发使用）。
--   3. retouch        —— 开发库
--      retouch_test   —— 集成测试库

CREATE DATABASE IF NOT EXISTS retouch
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

CREATE DATABASE IF NOT EXISTS retouch_test
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'retouch'@'localhost' IDENTIFIED BY 'retouch_dev';

-- 如果 retouch 用户已存在但密码不是 retouch_dev，取消下面一行注释后重新执行：
-- ALTER USER 'retouch'@'localhost' IDENTIFIED BY 'retouch_dev';

GRANT ALL PRIVILEGES ON retouch.* TO 'retouch'@'localhost';
GRANT ALL PRIVILEGES ON retouch_test.* TO 'retouch'@'localhost';
FLUSH PRIVILEGES;

-- 验证（可选）
SELECT SCHEMA_NAME, DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME
FROM information_schema.SCHEMATA
WHERE SCHEMA_NAME IN ('retouch', 'retouch_test');
