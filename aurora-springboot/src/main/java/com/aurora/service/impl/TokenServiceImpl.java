package com.aurora.service.impl;

import com.aurora.model.dto.UserDetailsDTO;
import com.aurora.service.RedisService;
import com.aurora.service.TokenService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import javax.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

import static com.aurora.constant.AuthConstant.*;
import static com.aurora.constant.RedisConstant.LOGIN_USER;
import static com.aurora.constant.RedisConstant.BUSINESS_SESSION;


@Service
public class TokenServiceImpl implements TokenService {

    private static final String BLOG_SESSION = "aurora:blog:session:";

    @Value("${aurora.oidc.enabled:false}")
    private boolean oidcEnabled;

    @Autowired
    private StringRedisTemplate sessions;

    @Value("${jwt.secret}")
    private String secret;

    @Autowired
    private RedisService redisService;

    @Override
    public String createToken(UserDetailsDTO userDetailsDTO) {
        if (oidcEnabled && userDetailsDTO.getAuthSubject() == null) throw new IllegalStateException("OIDC required");
        refreshToken(userDetailsDTO);
        String userId = userDetailsDTO.getId().toString();
        return issue(userId, userDetailsDTO.getAuthSubject());
    }

    @Override
    public String createToken(String subject) {
        if (oidcEnabled) throw new IllegalStateException("OIDC required");
        return issue(subject, null);
    }

    private String issue(String subject, Integer authSubject) {
        SignatureAlgorithm signatureAlgorithm = SignatureAlgorithm.HS256;
        SecretKey secretKey = generalKey();
        JwtBuilder jwt = Jwts.builder().setId(getUuid()).setSubject(subject)
                .setIssuer("huaweimian");
        if (oidcEnabled) {
            // Both clients share a generation until logout. Each JWT also has its own deadline.
            String key = BLOG_SESSION + subject;
            Duration lifetime = Duration.ofSeconds(EXPIRE_TIME);
            sessions.opsForValue().setIfAbsent(key, getUuid(), lifetime);
            String generation = sessions.opsForValue().get(key);
            if (generation == null) throw new IllegalStateException("Login session ended");
            sessions.expire(key, lifetime);
            String shared = BUSINESS_SESSION + authSubject;
            sessions.opsForValue().setIfAbsent(shared, getUuid(), lifetime);
            String authGeneration = sessions.opsForValue().get(shared);
            if (authGeneration == null) throw new IllegalStateException("Auth session ended");
            sessions.expire(shared, lifetime);
            jwt.claim("authId", authSubject.toString()).claim("authSid", authGeneration);
            jwt.claim("sid", generation).setExpiration(new Date(System.currentTimeMillis() + lifetime.toMillis()));
        }
        return jwt.signWith(signatureAlgorithm, secretKey).compact();
    }

    @Override
    public void refreshToken(UserDetailsDTO userDetailsDTO) {
        LocalDateTime currentTime = LocalDateTime.now();
        userDetailsDTO.setExpireTime(currentTime.plusSeconds(EXPIRE_TIME));
        String userId = userDetailsDTO.getId().toString();
        redisService.hSet(LOGIN_USER, userId, userDetailsDTO, EXPIRE_TIME);
    }

    @Override
    public void renewToken(UserDetailsDTO userDetailsDTO) {
        LocalDateTime expireTime = userDetailsDTO.getExpireTime();
        LocalDateTime currentTime = LocalDateTime.now();
        if (Duration.between(currentTime, expireTime).toMinutes() <= TWENTY_MINUTES) {
            refreshToken(userDetailsDTO);
        }
    }

    @Override
    public Claims parseToken(String token) {
        SecretKey secretKey = generalKey();
        return Jwts.parser().setSigningKey(secretKey).parseClaimsJws(token).getBody();
    }

    @Override
    public UserDetailsDTO getUserDetailDTO(HttpServletRequest request) {
        String token = Optional.ofNullable(request.getHeader(TOKEN_HEADER)).orElse("").replaceFirst(TOKEN_PREFIX, "");
        if (StringUtils.hasText(token) && !token.equals("null")) {
            Claims claims;
            try {
                claims = parseToken(token);
            } catch (JwtException | IllegalArgumentException invalid) {
                return null;
            }
            String userId = claims.getSubject();
            String sid = claims.get("sid", String.class);
            if (oidcEnabled || sid != null) {
                String authId = claims.get("authId", String.class);
                String authSid = claims.get("authSid", String.class);
                if (sid == null || authId == null || authSid == null
                        || !sid.equals(sessions.opsForValue().get(BLOG_SESSION + userId))
                        || !authSid.equals(sessions.opsForValue().get(BUSINESS_SESSION + authId))) {
                    return null;
                }
            }
            return (UserDetailsDTO) redisService.hGet(LOGIN_USER, userId);
        }
        return null;
    }

    @Override
    public void delLoginUser(Integer userId) {
        sessions.delete(BLOG_SESSION + userId);
        redisService.hDel(LOGIN_USER, String.valueOf(userId));
    }

    public String getUuid() {
        return UUID.randomUUID().toString().replaceAll("-", "");
    }

    public SecretKey generalKey() {
        byte[] encodedKey = Base64.getDecoder().decode(secret);
        return new SecretKeySpec(encodedKey, 0, encodedKey.length, "AES");
    }

}
