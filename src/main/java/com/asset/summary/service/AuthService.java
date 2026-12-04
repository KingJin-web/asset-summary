package com.asset.summary.service;

import com.asset.summary.common.BizException;
import com.asset.summary.domain.UserAccount;
import com.asset.summary.dto.SessionVO;
import com.asset.summary.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 账号与密码管理：首次启动创建管理员、修改密码。
 *
 * <p>密码只以 bcrypt 哈希落库；初始密码若未通过环境变量指定则随机生成，
 * 仅打印到控制台（不写入日志文件，避免明文长期留存）。</p>
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String ALPHABET_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String ALPHABET_LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String ALPHABET_DIGIT = "23456789";
    private static final String ALPHABET_ALL = ALPHABET_UPPER + ALPHABET_LOWER + ALPHABET_DIGIT;
    private static final int PASSWORD_LENGTH = 16;
    private static final int MIN_LENGTH = 10;
    private static final int MAX_LENGTH = 64;
    private static final Set<String> WEAK_PASSWORDS = Set.of(
            "1234567890", "123456789", "password", "password123", "qwertyuiop",
            "admin12345", "administrator", "woaini1314", "a123456789", "abc123456");

    private final UserRepository repository;
    private final PasswordEncoder encoder;
    private final String adminUsername;
    private final String adminPassword;
    private final String resetPassword;
    private final SecureRandom random = new SecureRandom();

    public AuthService(UserRepository repository,
                       org.springframework.security.crypto.password.PasswordEncoder encoder,
                       @Value("${app.security.admin-username:admin}") String adminUsername,
                       @Value("${app.security.admin-password:}") String adminPassword,
                       @Value("${app.security.reset-password:}") String resetPassword) {
        this.repository = repository;
        this.encoder = encoder;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
        this.resetPassword = resetPassword;
    }

    /**
     * 首次启动创建管理员；显式传入 reset-password 时强制重置密码（找回入口）。
     */
    public void bootstrapCredentials() {
        if (!repository.existsAny()) {
            createAdmin();
            return;
        }
        if (StringUtils.hasText(resetPassword)) {
            int updated = repository.resetPassword(adminUsername, encoder.encode(resetPassword), now());
            if (updated == 0) {
                log.warn("重置密码失败：账号 {} 不存在", adminUsername);
            } else {
                log.warn("已按启动参数重置账号 {} 的密码，请登录后立即修改，并从启动命令中移除该参数", adminUsername);
            }
        }
    }

    public SessionVO describe(String username) {
        UserAccount user = requireUser(username);
        return new SessionVO(user.username(), displayName(user), user.mustChangePassword(), user.lastLoginAt());
    }

    /**
     * 修改密码：校验原密码 → 校验新密码强度 → 更新哈希。
     */
    public SessionVO changePassword(String username, String currentPassword, String newPassword) {
        UserAccount user = requireUser(username);
        if (!StringUtils.hasText(currentPassword) || !encoder.matches(currentPassword, user.passwordHash())) {
            throw new BizException("当前密码不正确");
        }
        validateNewPassword(username, currentPassword, newPassword);
        repository.updatePassword(user.id(), encoder.encode(newPassword), now());
        log.info("账号 {} 修改密码成功", username);
        return describe(username);
    }

    private void createAdmin() {
        boolean generated = !StringUtils.hasText(adminPassword);
        String password = generated ? randomPassword() : adminPassword;
        repository.insert(adminUsername, encoder.encode(password), "管理员", generated, now());
        log.info("已创建登录账号：{}", adminUsername);
        if (generated) {
            // 只输出到控制台：日志文件里不留明文密码
            System.out.println();
            System.out.println("========================================================");
            System.out.println("  首次启动，已生成初始登录密码（仅显示这一次）");
            System.out.println("  账号：" + adminUsername);
            System.out.println("  密码：" + password);
            System.out.println("  请立即登录并修改密码；忘记后可用启动参数");
            System.out.println("  --app.security.reset-password=新密码 重置");
            System.out.println("========================================================");
            System.out.println();
        }
    }

    private String randomPassword() {
        List<Character> chars = new ArrayList<>(PASSWORD_LENGTH);
        chars.add(pick(ALPHABET_UPPER));
        chars.add(pick(ALPHABET_LOWER));
        chars.add(pick(ALPHABET_DIGIT));
        while (chars.size() < PASSWORD_LENGTH) {
            chars.add(pick(ALPHABET_ALL));
        }
        Collections.shuffle(chars, random);
        StringBuilder sb = new StringBuilder(PASSWORD_LENGTH);
        chars.forEach(sb::append);
        return sb.toString();
    }

    private char pick(String alphabet) {
        return alphabet.charAt(random.nextInt(alphabet.length()));
    }

    private void validateNewPassword(String username, String currentPassword, String newPassword) {
        if (!StringUtils.hasText(newPassword)) {
            throw new BizException("新密码不能为空");
        }
        if (newPassword.length() < MIN_LENGTH || newPassword.length() > MAX_LENGTH) {
            throw new BizException("新密码长度需在 " + MIN_LENGTH + " 到 " + MAX_LENGTH + " 位之间");
        }
        if (newPassword.equals(currentPassword)) {
            throw new BizException("新密码不能与当前密码相同");
        }
        String lower = newPassword.toLowerCase(Locale.ROOT);
        if (lower.contains(username.toLowerCase(Locale.ROOT))) {
            throw new BizException("新密码不能包含账号名");
        }
        if (WEAK_PASSWORDS.contains(lower)) {
            throw new BizException("新密码过于常见，请换一个");
        }
        if (characterClasses(newPassword) < 2) {
            throw new BizException("新密码需包含字母、数字、符号中的至少两类");
        }
    }

    private int characterClasses(String password) {
        boolean lower = false;
        boolean upper = false;
        boolean digit = false;
        boolean symbol = false;
        for (char c : password.toCharArray()) {
            if (Character.isLowerCase(c)) {
                lower = true;
            } else if (Character.isUpperCase(c)) {
                upper = true;
            } else if (Character.isDigit(c)) {
                digit = true;
            } else {
                symbol = true;
            }
        }
        return (lower ? 1 : 0) + (upper ? 1 : 0) + (digit ? 1 : 0) + (symbol ? 1 : 0);
    }

    private UserAccount requireUser(String username) {
        return repository.findByUsername(username)
                .orElseThrow(() -> new BizException("账号不存在"));
    }

    private String displayName(UserAccount user) {
        return StringUtils.hasText(user.displayName()) ? user.displayName() : user.username();
    }

    private String now() {
        return LocalDateTime.now().format(TIME);
    }
}
