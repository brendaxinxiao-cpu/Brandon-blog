-- Run once as a migration operator after creating both schemas. Stop writers first.
-- Set @issuer in the same mysql session. Never use --force.
START TRANSACTION;
CREATE TEMPORARY TABLE migration_guard (ok INT NOT NULL CHECK (ok=1));
INSERT INTO migration_guard SELECT
    COALESCE(@issuer REGEXP '^(https://[a-zA-Z0-9.-]+(:[0-9]+)?|http://127[.]0[.]0[.]1:19000)$', 0)
    AND NOT EXISTS (SELECT 1 FROM aurora_auth.auth_account)
    AND NOT EXISTS (SELECT 1 FROM aurora.t_oidc_identity)
    AND NOT EXISTS (SELECT 1 FROM aurora.t_user_auth a LEFT JOIN aurora.t_user_info i ON i.id=a.user_info_id
                    WHERE i.id IS NULL OR a.login_type<>1 OR a.password NOT LIKE '$2%' OR a.id<=0);
INSERT INTO aurora_auth.auth_account(id,username,password,login_type,is_disable,create_time,last_login_time)
SELECT a.id,a.username,a.password,a.login_type,i.is_disable,a.create_time,a.last_login_time
FROM aurora.t_user_auth a JOIN aurora.t_user_info i ON i.id=a.user_info_id;
INSERT INTO aurora.t_oidc_identity(issuer,subject_id,local_id)
SELECT @issuer,id,id FROM aurora_auth.auth_account;
INSERT INTO migration_guard SELECT
    (SELECT COUNT(*) FROM aurora.t_user_auth) = (SELECT COUNT(*) FROM aurora.t_oidc_identity);
DROP TEMPORARY TABLE migration_guard;
COMMIT;
