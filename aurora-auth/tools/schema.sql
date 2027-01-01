CREATE TABLE t_user_social (
    provider VARCHAR(20) NOT NULL,
    subject_id VARCHAR(64) NOT NULL,
    auth_id INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (provider, subject_id),
    UNIQUE KEY one_binding_per_provider (auth_id, provider),
    FOREIGN KEY (auth_id) REFERENCES t_user_auth (id)
);
