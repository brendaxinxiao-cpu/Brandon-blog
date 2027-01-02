CREATE TABLE t_oidc_identity (
    issuer VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    subject_id INT NOT NULL,
    local_id INT NOT NULL UNIQUE,
    PRIMARY KEY (issuer, subject_id),
    FOREIGN KEY (local_id) REFERENCES t_user_auth (id)
) ENGINE=InnoDB;
