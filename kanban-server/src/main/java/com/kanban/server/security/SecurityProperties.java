package com.kanban.server.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Externalized security and JWT configuration properties.
 */
@ConfigurationProperties(prefix = "kanban.security")
public class SecurityProperties {

    private Jwt jwt = new Jwt();
    private Auth auth = new Auth();

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Auth getAuth() {
        return auth;
    }

    public void setAuth(Auth auth) {
        this.auth = auth;
    }

    public static class Jwt {
        private String secret;
        private long accessTtlSeconds = 900;
        private long refreshTtlSeconds = 604800;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getAccessTtlSeconds() {
            return accessTtlSeconds;
        }

        public void setAccessTtlSeconds(long accessTtlSeconds) {
            this.accessTtlSeconds = accessTtlSeconds;
        }

        public long getRefreshTtlSeconds() {
            return refreshTtlSeconds;
        }

        public void setRefreshTtlSeconds(long refreshTtlSeconds) {
            this.refreshTtlSeconds = refreshTtlSeconds;
        }
    }

    public static class Auth {
        private int maxFailedAttempts = 5;
        private int lockoutMinutes = 15;
        private boolean exposeResetTokenInDev = false;
        private int rateLimitPerMinute = 30;

        public int getMaxFailedAttempts() {
            return maxFailedAttempts;
        }

        public void setMaxFailedAttempts(int maxFailedAttempts) {
            this.maxFailedAttempts = maxFailedAttempts;
        }

        public int getLockoutMinutes() {
            return lockoutMinutes;
        }

        public void setLockoutMinutes(int lockoutMinutes) {
            this.lockoutMinutes = lockoutMinutes;
        }

        public boolean isExposeResetTokenInDev() {
            return exposeResetTokenInDev;
        }

        public void setExposeResetTokenInDev(boolean exposeResetTokenInDev) {
            this.exposeResetTokenInDev = exposeResetTokenInDev;
        }

        public int getRateLimitPerMinute() {
            return rateLimitPerMinute;
        }

        public void setRateLimitPerMinute(int rateLimitPerMinute) {
            this.rateLimitPerMinute = rateLimitPerMinute;
        }
    }
}
