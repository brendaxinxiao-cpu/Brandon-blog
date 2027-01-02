package com.aurora.service.impl;

import com.aurora.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

class BlogIdentityServiceTest {
    private JdbcTemplate db;
    private BlogIdentityService service;
    private final String issuer = "https://auth.example.com";

    @BeforeEach
    void setup() {
        DriverManagerDataSource source = new DriverManagerDataSource("jdbc:h2:mem:blog;MODE=MySQL;DB_CLOSE_DELAY=-1");
        db = new JdbcTemplate(source);
        service = new BlogIdentityService(db, new DataSourceTransactionManager(source));
        db.execute("DROP ALL OBJECTS");
        db.execute("CREATE TABLE t_oidc_identity(issuer VARCHAR(255),subject_id INT,local_id INT UNIQUE,PRIMARY KEY(issuer,subject_id))");
        db.execute("CREATE TABLE t_user_auth(id INT AUTO_INCREMENT PRIMARY KEY,user_info_id INT,username VARCHAR(50),password VARCHAR(100),login_type INT,create_time TIMESTAMP)");
        db.execute("CREATE TABLE t_user_info(id INT AUTO_INCREMENT PRIMARY KEY,nickname VARCHAR(50),create_time TIMESTAMP)");
        db.execute("CREATE TABLE t_user_role(user_id INT,role_id INT)");
        db.execute("CREATE TABLE t_role(id INT,role_name VARCHAR(20),is_disable INT)");
        db.update("INSERT INTO t_role VALUES(1,'admin',0),(8,'user',0)");
        db.update("INSERT INTO t_user_auth(username) VALUES('owner')");
        db.update("INSERT INTO t_oidc_identity VALUES (?,77,1)",issuer);
    }

    @Test
    void onlyTrustedMappingResolvesOwner() {
        assertEquals(1, service.resolve(issuer,77,true));
        assertThrows(BizException.class, () -> service.resolve(issuer,1,true));
        assertThrows(BizException.class, () -> service.resolve("https://other.example.com",77,true));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM t_user_auth",Integer.class).intValue());
    }

    @Test
    void createsOnlyOrdinaryProfileOnce() {
        int id = service.resolve(issuer,1,false);
        assertNotEquals(1,id);
        assertEquals(id,service.resolve(issuer,1,false));
        assertEquals("!",db.queryForObject("SELECT password FROM t_user_auth WHERE id=?",String.class,id));
        assertEquals(8,db.queryForObject("SELECT role_id FROM t_user_role",Integer.class).intValue());
    }

    @Test
    void missingRoleRollsBackProfile() {
        db.update("DELETE FROM t_role");
        assertThrows(BizException.class, () -> service.resolve(issuer,1,false));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM t_user_info",Integer.class).intValue());
    }
}
