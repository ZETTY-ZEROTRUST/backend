package com.zeti.domain.identity.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "user_public_id", nullable = false, updatable = false, unique = true)
    private UUID userPublicId;
    // 사용자 식별은 id, userPublicid로 구분함.

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;
    // 로그인 요청 : user@example.com + 비밀번호 : email로 사용자 조회 -> 계정 상태와 비밀번호 검증

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "display_name", length = 255)
    private String displayName;

    @Column(name = "status", nullable = false, length = 30)
    private String status;
    // 해당 계정 사용 가능 상태를 나타내는 필드

    @Column(name = "auth_version", nullable = false)
    private long authVersion;

    // 아래의 세 필드는 계정 생성, 계정 정보 변경, 로그인이라는 서로 다른 사건의 시각을 기록한다.
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    // protected 생성자는 JPA가 DB에서 조회한 값으로 User 객체를 구성할 때 사용하는 기본 생성자
    protected User() {
    }

    // 애플리케이션에서 신규 사용자의 객체를 만들 때 사용하는 생성자
    public User(
            UUID userPublicId,
            String email,
            String encodedPassword,
            String displayName,
            Instant now
    ) {
        if (userPublicId == null || now == null) {
            throw new IllegalArgumentException(
                    "userPublicId and now are required"
            );
        }

        if (email == null || email.isBlank() || email.length() > 255) {
            throw new IllegalArgumentException("Invalid email");
        }

        if (encodedPassword == null || encodedPassword.isBlank() || encodedPassword.length() > 255) {
            throw new IllegalArgumentException("Invalid password hash");
        }

        if (displayName != null && displayName.length() > 255) {
            throw new IllegalArgumentException("Display name is too long");
        }

        this.userPublicId = userPublicId;
        this.email = email;
        this.passwordHash = encodedPassword;
        this.displayName = displayName;

        this.status = "active";
        this.authVersion = 0L;

        this.createdAt = now;
        this.updatedAt = now;
        this.lastLoginAt = null;
    }

    public Long getId() {
        return id;
    }

    public UUID getUserPublicId() {
        return userPublicId;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getStatus() {
        return status;
    }

    public long getAuthVersion() {
        return authVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    // 로그인 시간 기록
    public void markLoggedIn(Instant at) {
        if (at == null) {
            throw new IllegalArgumentException("Login time is required");
        }

        this.lastLoginAt = at;  // 마지막 로그인 시각 갱신
        this.updatedAt = at;  // 사용자의 로그인 기록도 계정 정보의 하나로 보고, 변경 시각도 updatedAt으로 관리하고자 하는 목적
    }

    public void changePassword(String encodedPassword, Instant at) {
        if (encodedPassword == null || encodedPassword.isBlank() || encodedPassword.length() > 255) {
            throw new IllegalArgumentException("Invalid password hash");
        }

        if (at == null) {
            throw new IllegalArgumentException("Password change time is required");
        }

        this.passwordHash = encodedPassword;
        this.authVersion += 1;  // 비밀번호를 바꿨으므로 기존의 session과는 다른 인증 상태를 가지므로 authVersion을 1 증가시켜야 함.
        this.updatedAt = at;
    }
}
