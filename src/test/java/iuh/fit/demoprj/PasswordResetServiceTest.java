package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import iuh.fit.demoprj.model.entity.PasswordResetToken;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.PasswordResetTokenRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.MailService;
import iuh.fit.demoprj.service.PasswordResetService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

class PasswordResetServiceTest {

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final PasswordResetTokenRepository tokens = mock(PasswordResetTokenRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final MailService mailService = mock(MailService.class);
    private final PasswordResetService service =
            new PasswordResetService(accounts, tokens, encoder, mailService, 30);

    private UserAccount user() {
        return new UserAccount("Nguyễn Văn A", "customer@example.com", "old-hash", Role.CUSTOMER);
    }

    @Test
    void requestResetSendsMailForExistingAccount() {
        UserAccount user = user();
        when(accounts.findByEmailIgnoreCase("customer@example.com"))
                .thenReturn(Optional.of(user));

        service.requestReset("customer@example.com");

        ArgumentCaptor<PasswordResetToken> captor =
                ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokens).save(captor.capture());
        PasswordResetToken saved = captor.getValue();
        assertFalse(saved.getToken().isBlank());
        assertTrue(saved.getExpiresAt().isAfter(Instant.now().plusSeconds(29 * 60)));
        assertTrue(saved.getExpiresAt().isBefore(Instant.now().plusSeconds(31 * 60)));
        verify(mailService).sendPasswordReset(user, saved.getToken());
    }

    @Test
    void requestResetIgnoresUnknownEmailSilently() {
        when(accounts.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

        service.requestReset("ghost@example.com");

        verify(tokens, never()).save(any());
        verify(mailService, never()).sendPasswordReset(any(), anyString());
    }

    @Test
    void resetPasswordWithValidTokenChangesPasswordAndConsumesToken() {
        UserAccount user = user();
        PasswordResetToken token = new PasswordResetToken(user, "tok",
                Instant.now().plusSeconds(1800));
        when(tokens.findByToken("tok")).thenReturn(Optional.of(token));
        when(encoder.encode("newpassword")).thenReturn("new-hash");

        service.resetPassword("tok", "newpassword", "newpassword");

        assertEquals("new-hash", user.getPassword());
        verify(accounts).save(user);
        verify(tokens).deleteByAccountId(user.getId());
    }

    @Test
    void resetPasswordWithExpiredTokenThrows() {
        PasswordResetToken token = new PasswordResetToken(user(), "tok",
                Instant.now().minusSeconds(60));
        when(tokens.findByToken("tok")).thenReturn(Optional.of(token));

        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("tok", "newpassword", "newpassword"));
        verify(accounts, never()).save(any());
    }

    @Test
    void resetPasswordWithUnknownTokenThrows() {
        when(tokens.findByToken("nope")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("nope", "newpassword", "newpassword"));
        verify(accounts, never()).save(any());
    }

    @Test
    void resetPasswordWithMismatchedConfirmationThrows() {
        PasswordResetToken token = new PasswordResetToken(user(), "tok",
                Instant.now().plusSeconds(1800));
        when(tokens.findByToken("tok")).thenReturn(Optional.of(token));

        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("tok", "newpassword", "different"));
        verify(accounts, never()).save(any());
    }

    @Test
    void isValidTokenChecksExpiryAndUnknown() {
        when(tokens.findByToken("good")).thenReturn(Optional.of(
                new PasswordResetToken(user(), "good", Instant.now().plusSeconds(1800))));
        when(tokens.findByToken("old")).thenReturn(Optional.of(
                new PasswordResetToken(user(), "old", Instant.now().minusSeconds(60))));
        when(tokens.findByToken("nope")).thenReturn(Optional.empty());

        assertTrue(service.isValidToken("good"));
        assertFalse(service.isValidToken("old"));
        assertFalse(service.isValidToken("nope"));
        assertFalse(service.isValidToken(null));
    }
}
