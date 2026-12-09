package com.kanban.server.service;

import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.ForgotPasswordRequest;
import com.kanban.common.dto.ForgotPasswordResponse;
import com.kanban.common.dto.LoginRequest;
import com.kanban.common.dto.RefreshTokenRequest;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.ResetPasswordRequest;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.AccountLockedException;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.UnauthorizedException;
import com.kanban.server.mapper.UserMapper;
import com.kanban.server.model.PasswordResetTokenEntity;
import com.kanban.server.model.RefreshTokenEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.PasswordResetTokenRepository;
import com.kanban.server.repository.RefreshTokenRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.JwtTokenProvider;
import com.kanban.server.security.SecurityProperties;
import com.kanban.server.security.TokenHashingUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Orchestrates user registration, authentication, token rotation, lockout, and recovery.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final SecurityProperties securityProperties;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            SecurityProperties securityProperties
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.securityProperties = securityProperties;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedUsername = request.username().trim();
        String normalizedEmail = request.email().trim().toLowerCase();

        if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw new ConflictException("Username is already taken");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email is already registered");
        }

        UserEntity user = new UserEntity();
        user.setUsername(normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setSystemRole(userRepository.count() == 0 ? Role.SUPER_ADMIN : Role.DEVELOPER);
        user.setAccountStatus(UserEntity.AccountStatus.ACTIVE);

        UserEntity saved = userRepository.save(user);
        log.info("Registered new user id={} role={}", saved.getId(), saved.getSystemRole());
        return issueTokenPair(saved);
    }

    @Transactional(noRollbackFor = {UnauthorizedException.class, AccountLockedException.class})
    public AuthResponse login(LoginRequest request) {
        String identifier = request.usernameOrEmail().trim();
        UserEntity user = userRepository.findByUsernameIgnoreCase(identifier)
                .or(() -> userRepository.findByEmailIgnoreCase(identifier))
                .orElseThrow(() -> new UnauthorizedException("Invalid username or password"));

        if (user.getAccountStatus() == UserEntity.AccountStatus.DISABLED) {
            throw new UnauthorizedException("Account is disabled");
        }

        Instant now = Instant.now();
        if (user.getLockedUntil() != null) {
            if (user.getLockedUntil().isAfter(now)) {
                throw new AccountLockedException("Account temporarily locked due to repeated failed login attempts");
            }
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
            user.setAccountStatus(UserEntity.AccountStatus.ACTIVE);
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(attempts);
            if (attempts >= securityProperties.getAuth().getMaxFailedAttempts()) {
                user.setLockedUntil(now.plus(securityProperties.getAuth().getLockoutMinutes(), ChronoUnit.MINUTES));
                user.setAccountStatus(UserEntity.AccountStatus.LOCKED);
                userRepository.save(user);
                log.warn("Locked account userId={} after {} failed attempts", user.getId(), attempts);
                throw new AccountLockedException("Account temporarily locked due to repeated failed login attempts");
            }
            userRepository.save(user);
            throw new UnauthorizedException("Invalid username or password");
        }

        if (user.getFailedLoginAttempts() > 0) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        }

        return issueTokenPair(user);
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(RefreshTokenRequest request) {
        String tokenHash = TokenHashingUtil.sha256Hex(request.refreshToken().trim());
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        if (existing.isRevoked() || existing.getExpiresAt().isBefore(Instant.now())) {
            refreshTokenRepository.revokeAllActiveForUser(existing.getUser().getId());
            throw new UnauthorizedException("Refresh token is expired or revoked");
        }

        UserEntity user = existing.getUser();
        if (user.getAccountStatus() != UserEntity.AccountStatus.ACTIVE) {
            throw new UnauthorizedException("Account is not active");
        }

        existing.setRevoked(true);
        refreshTokenRepository.save(existing);
        return issueTokenPair(user);
    }

    @Transactional
    public void logout(Long authenticatedUserId, RefreshTokenRequest request) {
        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            String tokenHash = TokenHashingUtil.sha256Hex(request.refreshToken().trim());
            refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
                token.setRevoked(true);
                refreshTokenRepository.save(token);
            });
        }
        if (authenticatedUserId != null) {
            refreshTokenRepository.revokeAllActiveForUser(authenticatedUserId);
        }
    }

    @Transactional
    public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String devPreview = null;

        var userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (userOpt.isPresent()) {
            String rawToken = TokenHashingUtil.generateOpaqueToken();
            PasswordResetTokenEntity resetToken = new PasswordResetTokenEntity();
            resetToken.setUser(userOpt.get());
            resetToken.setTokenHash(TokenHashingUtil.sha256Hex(rawToken));
            resetToken.setExpiresAt(Instant.now().plus(30, ChronoUnit.MINUTES));
            passwordResetTokenRepository.save(resetToken);

            if (securityProperties.getAuth().isExposeResetTokenInDev()) {
                devPreview = rawToken;
            }
            log.info("Issued password reset token for userId={}", userOpt.get().getId());
        }

        return new ForgotPasswordResponse(
                "If an account exists for that email, a password recovery token has been issued.",
                devPreview
        );
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String hash = TokenHashingUtil.sha256Hex(request.token().trim());
        PasswordResetTokenEntity resetToken = passwordResetTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new UnauthorizedException("Invalid password reset token"));

        if (resetToken.isUsed() || resetToken.getExpiresAt().isBefore(Instant.now())) {
            throw new UnauthorizedException("Password reset token has expired or already been used");
        }

        UserEntity user = resetToken.getUser();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        if (user.getAccountStatus() == UserEntity.AccountStatus.LOCKED) {
            user.setAccountStatus(UserEntity.AccountStatus.ACTIVE);
        }
        userRepository.save(user);

        resetToken.setUsed(true);
        passwordResetTokenRepository.save(resetToken);
        refreshTokenRepository.revokeAllActiveForUser(user.getId());
    }

    private AuthResponse issueTokenPair(UserEntity user) {
        String accessToken = jwtTokenProvider.generateAccessToken(
                user.getId(),
                user.getUsername(),
                user.getSystemRole()
        );
        String rawRefreshToken = TokenHashingUtil.generateOpaqueToken();

        RefreshTokenEntity refreshEntity = new RefreshTokenEntity();
        refreshEntity.setUser(user);
        refreshEntity.setTokenHash(TokenHashingUtil.sha256Hex(rawRefreshToken));
        refreshEntity.setExpiresAt(Instant.now().plusSeconds(securityProperties.getJwt().getRefreshTtlSeconds()));
        refreshTokenRepository.save(refreshEntity);

        return new AuthResponse(
                accessToken,
                rawRefreshToken,
                jwtTokenProvider.getAccessTtlSeconds(),
                UserMapper.toProfileDto(user)
        );
    }
}
