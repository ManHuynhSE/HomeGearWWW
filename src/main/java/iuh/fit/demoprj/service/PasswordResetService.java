package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.PasswordResetToken;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.repository.PasswordResetTokenRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Forgot/reset password via a single-use link sent to the account's verified
 * email. The reset request never reveals whether an email is registered:
 * unknown addresses silently do nothing, so the flow cannot be used to
 * enumerate accounts.
 */
@Service
public class PasswordResetService {
    private final UserAccountRepository accounts;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;
    private final int tokenValidMinutes;

    public PasswordResetService(UserAccountRepository accounts,
                                PasswordResetTokenRepository tokens,
                                PasswordEncoder passwordEncoder,
                                MailService mailService,
                                @Value("${homegear.password-reset.token-valid-minutes:30}") int tokenValidMinutes) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.mailService = mailService;
        this.tokenValidMinutes = tokenValidMinutes;
    }

    @Transactional
    public void requestReset(String email) {
        if (email == null || email.isBlank()) return;
        Optional<UserAccount> account = accounts.findByEmailIgnoreCase(email.trim().toLowerCase());
        if (account.isEmpty()) return;
        UserAccount user = account.get();
        tokens.deleteByAccountId(user.getId());
        String tokenValue = UUID.randomUUID().toString().replace("-", "");
        PasswordResetToken token = new PasswordResetToken(user, tokenValue,
                Instant.now().plus(Duration.ofMinutes(tokenValidMinutes)));
        tokens.save(token);
        mailService.sendPasswordReset(user, tokenValue);
    }

    public boolean isValidToken(String tokenValue) {
        if (tokenValue == null || tokenValue.isBlank()) return false;
        return tokens.findByToken(tokenValue).map(PasswordResetToken::isUsable).orElse(false);
    }

    @Transactional
    public void resetPassword(String tokenValue, String newPassword, String confirmPassword) {
        PasswordResetToken token = tokens.findByToken(tokenValue == null ? "" : tokenValue)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn."));
        if (!token.isUsable()) {
            throw new IllegalArgumentException(
                    "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn.");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new IllegalArgumentException("Mật khẩu mới phải có tối thiểu 8 ký tự.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new IllegalArgumentException("Xác nhận mật khẩu mới không khớp.");
        }
        UserAccount account = token.getAccount();
        account.setPassword(passwordEncoder.encode(newPassword));
        accounts.save(account);
        // Single use: drop every reset token for this account, including this one.
        tokens.deleteByAccountId(account.getId());
    }
}
