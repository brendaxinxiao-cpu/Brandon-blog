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

CREATE TABLE t_user_social (
    provider VARCHAR(20) NOT NULL,
    subject_id VARCHAR(64) NOT NULL,
    auth_id INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (provider, subject_id),
    UNIQUE KEY one_binding_per_provider (auth_id, provider),
    FOREIGN KEY (auth_id) REFERENCES auth_account (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
