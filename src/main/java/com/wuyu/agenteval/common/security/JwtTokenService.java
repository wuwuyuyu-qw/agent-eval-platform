package com.wuyu.agenteval.common.security;

import com.wuyu.agenteval.common.config.JwtProperties;
import com.wuyu.agenteval.common.enums.ErrorCode;
import com.wuyu.agenteval.common.exception.BusinessException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * Service for JWT issuing and parsing.
 */
@Component
@RequiredArgsConstructor
public class JwtTokenService {

    private final JwtProperties jwtProperties;
    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        if (!StringUtils.hasText(jwtProperties.getSecret())) {
            throw new IllegalStateException("jwt.secret must not be blank");
        }
        this.secretKey = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(AuthUser authUser) {
        Instant now = Instant.now();
        Instant expireAt = now.plusSeconds(jwtProperties.getExpireSeconds());
        return Jwts.builder()
                .subject(String.valueOf(authUser.getUserId()))
                .claim("username", authUser.getUsername())
                .claim("role", authUser.getRole())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expireAt))
                .signWith(secretKey)
                .compact();
    }

    public AuthUser parseToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String subject = claims.getSubject();
            if (!StringUtils.hasText(subject)) {
                throw new BusinessException(ErrorCode.TOKEN_INVALID, "token subject is missing");
            }
            return AuthUser.builder()
                    .userId(Long.parseLong(subject))
                    .username(claims.get("username", String.class))
                    .role(claims.get("role", String.class))
                    .build();
        } catch (ExpiredJwtException ex) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID, "token is expired");
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID, "token is invalid");
        }
    }

    public long getExpireSeconds() {
        return jwtProperties.getExpireSeconds();
    }
}
