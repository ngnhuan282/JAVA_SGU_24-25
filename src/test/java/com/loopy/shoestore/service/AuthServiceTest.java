package com.loopy.shoestore.service;

import com.loopy.shoestore.common.AuthenticationException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.repository.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mindrot.jbcrypt.BCrypt;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-29T03:00:00Z");
    private static final String HASH_ADMIN123 = BCrypt.hashpw("admin123", BCrypt.gensalt(4));

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AuditService auditService;

    @Mock
    private TransactionManager txManager;

    private SessionContext sessionContext;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        sessionContext = new SessionContext();
        lenient().doAnswer(inv -> {
            ((Runnable) inv.getArgument(0)).run();
            return null;
        }).when(txManager).executeInTransactionWithoutResult(any());

        Clock fixedClock = Clock.fixed(FIXED_INSTANT, ZONE);
        authService = new AuthService(accountRepository, sessionContext, auditService, txManager, fixedClock);
    }

    @Test
    void login_success_setsSessionAndResetsFailures() {
        Account account = sampleAccount(2, null, true, true);
        when(accountRepository.findByUsername("admin")).thenReturn(Optional.of(account));

        AuthenticatedUser user = authService.login("admin", "admin123");

        assertEquals("admin", user.username());
        assertEquals(Role.ADMIN, user.role());
        assertTrue(sessionContext.isAuthenticated());
        verify(accountRepository).recordLoginSuccess(eq(1L), eq(LocalDateTime.ofInstant(FIXED_INSTANT, ZONE)));
        verify(auditService).recordForActor(eq(1L), eq("admin"), eq("LOGIN_SUCCESS"), eq("ACCOUNT"), eq("1"), isNull(), any());
    }

    @Test
    void login_wrongPassword_incrementsFailedAttemptsWithoutLockBeforeThreshold() {
        Account account = sampleAccount(2, null, true, true);
        when(accountRepository.findByUsername("admin")).thenReturn(Optional.of(account));

        AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> authService.login("admin", "wrongpass"));

        assertTrue(ex.getMessage().contains("còn 2 lần thử"));
        verify(accountRepository).recordLoginFailure(1L, 3, null);
        verify(auditService, never()).recordForActor(any(), any(), eq("ACCOUNT_LOCKED"), any(), any(), any(), any());
    }

    @Test
    void login_fifthFailedAttempt_locksAccountFor15MinutesAndWritesAuditLog() {
        Account account = sampleAccount(4, null, true, true);
        when(accountRepository.findByUsername("admin")).thenReturn(Optional.of(account));

        LocalDateTime expectedLockUntil = LocalDateTime.ofInstant(FIXED_INSTANT, ZONE)
                .plusMinutes(AuthService.LOCKOUT_DURATION_MINUTES);

        AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> authService.login("admin", "wrongpass"));

        assertTrue(ex.getMessage().contains("tạm khóa"));
        verify(accountRepository).recordLoginFailure(1L, 5, expectedLockUntil);
        verify(auditService).recordForActor(eq(1L), eq("admin"), eq("ACCOUNT_LOCKED"), eq("ACCOUNT"), eq("1"), any(), any());
    }

    @Test
    void login_whenAccountCurrentlyLocked_rejectsEvenValidPassword() {
        LocalDateTime lockedUntil = LocalDateTime.ofInstant(FIXED_INSTANT, ZONE).plusMinutes(10);
        Account account = sampleAccount(5, lockedUntil, true, true);
        when(accountRepository.findByUsername("admin")).thenReturn(Optional.of(account));

        AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> authService.login("admin", "admin123"));

        assertTrue(ex.getMessage().contains("đang bị tạm khóa"));
        assertFalse(sessionContext.isAuthenticated());
        verify(accountRepository, never()).recordLoginSuccess(any(Long.class), any());
    }

    @Test
    void login_whenLockExpired_allowsValidLoginAgain() {
        LocalDateTime expiredLock = LocalDateTime.ofInstant(FIXED_INSTANT, ZONE).minusMinutes(1);
        Account account = sampleAccount(5, expiredLock, true, true);
        when(accountRepository.findByUsername("admin")).thenReturn(Optional.of(account));

        AuthenticatedUser user = authService.login("admin", "admin123");

        assertEquals("admin", user.username());
        assertTrue(sessionContext.isAuthenticated());
    }

    @Test
    void login_inactiveAccount_throwsAuthenticationException() {
        Account account = sampleAccount(0, null, false, true);
        when(accountRepository.findByUsername("admin")).thenReturn(Optional.of(account));

        assertThrows(AuthenticationException.class, () -> authService.login("admin", "admin123"));
        assertFalse(sessionContext.isAuthenticated());
    }

    @Test
    void changePassword_validatesOldAndNewPassword() {
        Account account = sampleAccount(0, null, true, true);
        sessionContext.setCurrentUser(new AuthenticatedUser(1L, 1L, "NV001", "admin", "Nguyễn An", Role.ADMIN));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(ValidationException.class, () -> authService.changePassword("admin123", "123"));
        assertThrows(AuthenticationException.class, () -> authService.changePassword("wrong", "newpass123"));

        authService.changePassword("admin123", "newpass123");
        verify(accountRepository).updatePasswordHash(eq(1L), any(String.class));
        verify(auditService).record("PASSWORD_CHANGED", "ACCOUNT", "1", null, null);
    }

    private static Account sampleAccount(int failedAttempts, LocalDateTime lockedUntil, boolean active, boolean empActive) {
        LocalDateTime ts = LocalDateTime.ofInstant(FIXED_INSTANT, ZONE);
        return new Account(
                1L, 1L, "NV001", "Nguyễn An", empActive,
                "admin", HASH_ADMIN123, Role.ADMIN,
                failedAttempts, lockedUntil, active, null, ts, ts
        );
    }
}
