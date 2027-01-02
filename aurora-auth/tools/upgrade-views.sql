-- Only for the empty view-based Tencent installation, before first Auth deployment.
USE aurora_auth;
CREATE TEMPORARY TABLE upgrade_guard (ok INT NOT NULL CHECK (ok=1));
INSERT INTO upgrade_guard SELECT NOT EXISTS(SELECT 1 FROM t_user_social)
  AND NOT EXISTS(SELECT 1 FROM oauth2_authorization)
  AND (SELECT COUNT(*) FROM information_schema.views WHERE table_schema='aurora_auth'
       AND table_name IN ('t_user_auth','t_user_role','t_user_info','t_role'))=4;
CREATE TABLE auth_account (
    id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(191) COLLATE utf8mb4_0900_as_ci NOT NULL UNIQUE,
    password VARCHAR(100) NOT NULL,
    login_type TINYINT NOT NULL,
    is_disable TINYINT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_login_time DATETIME,
    ip_address VARCHAR(50)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE t_user_social DROP FOREIGN KEY t_user_social_ibfk_1,
    ADD CONSTRAINT fk_social_account FOREIGN KEY (auth_id) REFERENCES auth_account (id);
DROP VIEW aurora_auth.t_user_auth, aurora_auth.t_user_info, aurora_auth.t_role, aurora_auth.t_user_role;
DROP TEMPORARY TABLE upgrade_guard;
