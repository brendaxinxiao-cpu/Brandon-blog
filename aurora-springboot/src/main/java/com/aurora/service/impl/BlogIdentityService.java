package com.aurora.service.impl;

import com.aurora.exception.BizException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;

/** Resolve only an issuer + subject pair returned by the configured OIDC server. */
@Service
@ConditionalOnProperty(name = "aurora.oidc.enabled", havingValue = "true")
public class BlogIdentityService {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    public BlogIdentityService(JdbcTemplate db, PlatformTransactionManager manager) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
    }

    private Integer find(String issuer, int subject) {
        return db.queryForList("SELECT local_id FROM t_oidc_identity WHERE issuer=? AND subject_id=?",
                Integer.class, issuer, subject).stream().findFirst().orElse(null);
    }

    public int resolve(String issuer, int subject, boolean admin) {
        Integer local = find(issuer, subject);
        if (local != null) return local;
        if (admin) throw new BizException("账号已禁用或没有访问权限");
        try {
            return tx.execute(status -> provision(issuer, subject));
        } catch (DuplicateKeyException race) {
            // The losing transaction rolled back its user, profile and role together.
            Integer winner = find(issuer, subject);
            if (winner == null) throw race;
            return winner;
        }
    }

    private int provision(String issuer, int subject) {
        int profile = insert("INSERT INTO t_user_info(nickname,create_time) VALUES (?,NOW())",
                "用户" + UUID.randomUUID().toString().substring(0, 8));
        int roles = db.update("INSERT INTO t_user_role(user_id,role_id) " +
                "SELECT ?,id FROM t_role WHERE role_name='user' AND is_disable=0", profile);
        if (roles != 1) throw new BizException("请检查博客普通用户角色配置");
        // Local compatibility record for existing admin queries. No usable password.
        int local = insert("INSERT INTO t_user_auth(user_info_id,username,password,login_type,create_time) " +
                "VALUES (?,?,'!',6,NOW())", profile, "oidc:" + UUID.randomUUID());
        db.update("INSERT INTO t_oidc_identity(issuer,subject_id,local_id) VALUES (?,?,?)", issuer, subject, local);
        return local;
    }

    private int insert(String sql, Object... args) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        db.update(connection -> {
            PreparedStatement stmt = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) stmt.setObject(i + 1, args[i]);
            return stmt;
        }, keys);
        return keys.getKey().intValue();
    }
}
