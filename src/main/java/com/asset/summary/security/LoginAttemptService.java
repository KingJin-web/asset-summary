package com.asset.summary.security;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败计数与临时锁定，抵御密码爆破。
 *
 * <p>按「来源 IP」和「账号」两个维度分别计数：同一 IP 连续失败 5 次锁 15 分钟，
 * 同一账号被连续试错 5 次同样锁定。计数放在内存里——本系统是单实例部署，
 * 重启即清空，对个人账本这个强度足够；多实例部署需换成 Redis。</p>
 */
@Component
public class LoginAttemptService {

    static final int MAX_ATTEMPTS = 5;
    private static final long WINDOW_MILLIS = 15 * 60 * 1000L;
    private static final long LOCK_MILLIS = 15 * 60 * 1000L;
    private static final int MAX_TRACKED_KEYS = 5000;

    private record Attempt(int failures, long windowStart, long lockedUntil) {
    }

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    /** 返回剩余锁定秒数，未锁定返回 0 */
    public long lockedSeconds(String ip, String username) {
        long now = System.currentTimeMillis();
        long byIp = remaining(ipKey(ip), now);
        long byUser = remaining(userKey(username), now);
        return Math.max(byIp, byUser);
    }

    public long recordFailure(String ip, String username) {
        long now = System.currentTimeMillis();
        bump(ipKey(ip), now);
        if (username != null && !username.isBlank()) {
            bump(userKey(username), now);
        }
        return lockedSeconds(ip, username);
    }

    public void recordSuccess(String ip, String username) {
        attempts.remove(ipKey(ip));
        if (username != null && !username.isBlank()) {
            attempts.remove(userKey(username));
        }
    }

    private void bump(String key, long now) {
        attempts.compute(key, (k, old) -> {
            if (old == null || now - old.windowStart() > WINDOW_MILLIS) {
                return new Attempt(1, now, 0);
            }
            int failures = old.failures() + 1;
            long lockedUntil = failures >= MAX_ATTEMPTS ? now + LOCK_MILLIS : old.lockedUntil();
            return new Attempt(failures, old.windowStart(), lockedUntil);
        });
        if (attempts.size() > MAX_TRACKED_KEYS) {
            attempts.entrySet().removeIf(e -> e.getValue().lockedUntil() < now
                    && now - e.getValue().windowStart() > WINDOW_MILLIS);
        }
    }

    private long remaining(String key, long now) {
        Attempt attempt = attempts.get(key);
        if (attempt == null || attempt.lockedUntil() <= now) {
            return 0;
        }
        return (attempt.lockedUntil() - now + 999) / 1000;
    }

    private String ipKey(String ip) {
        return "ip:" + (ip == null ? "unknown" : ip);
    }

    private String userKey(String username) {
        return "user:" + (username == null ? "" : username.trim().toLowerCase(Locale.ROOT));
    }
}
