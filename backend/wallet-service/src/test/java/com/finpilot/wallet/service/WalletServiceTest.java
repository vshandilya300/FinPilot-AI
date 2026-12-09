package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.CreateWalletRequest;
import com.finpilot.wallet.entity.Wallet;
import com.finpilot.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

    @Mock
    private WalletRepository wallets;
    @Mock
    private WalletIdCache walletIdCache;

    @Test
    void createsZeroBalanceWalletForAuthenticatedUser() {
        UUID authenticatedUserId = UUID.randomUUID();
        when(wallets.existsByUserId(authenticatedUserId)).thenReturn(false);
        when(wallets.saveAndFlush(any(Wallet.class))).thenAnswer(invocation -> invocation.getArgument(0));
        WalletService service = new WalletService(wallets, walletIdCache);

        var response = service.createWallet(authenticatedUserId, new CreateWalletRequest("USD"));

        ArgumentCaptor<Wallet> captor = ArgumentCaptor.forClass(Wallet.class);
        verify(wallets).saveAndFlush(captor.capture());
        Wallet saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(authenticatedUserId);
        assertThat(saved.getCurrency()).isEqualTo("USD");
        assertThat(saved.getBalanceMinor()).isZero();
        assertThat(response.balanceMinor()).isZero();
    }

    @Test
    void rejectsUnsupportedCurrency() {
        UUID authenticatedUserId = UUID.randomUUID();
        when(wallets.existsByUserId(authenticatedUserId)).thenReturn(false);
        WalletService service = new WalletService(wallets, walletIdCache);

        assertThatThrownBy(() -> service.createWallet(authenticatedUserId, new CreateWalletRequest("ZZZ")))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(wallets, never()).saveAndFlush(any());
    }

    @Test
    void rejectsSecondWalletForTheSameUser() {
        UUID authenticatedUserId = UUID.randomUUID();
        when(wallets.existsByUserId(authenticatedUserId)).thenReturn(true);
        WalletService service = new WalletService(wallets, walletIdCache);

        assertThatThrownBy(() -> service.createWallet(authenticatedUserId, new CreateWalletRequest("USD")))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(wallets, never()).saveAndFlush(any());
    }

    @Test
    void returnsWalletByAuthenticatedUserIdOnly() {
        UUID authenticatedUserId = UUID.randomUUID();
        Wallet wallet = new Wallet(UUID.randomUUID(), authenticatedUserId, "USD", 0, 0, Instant.now());
        when(walletIdCache.getWalletId(eq(authenticatedUserId), any())).thenReturn(Optional.of(wallet.getId()));
        when(wallets.findById(wallet.getId())).thenReturn(Optional.of(wallet));
        WalletService service = new WalletService(wallets, walletIdCache);

        var response = service.getWallet(authenticatedUserId);

        assertThat(response.userId()).isEqualTo(authenticatedUserId);
        assertThat(response.id()).isEqualTo(wallet.getId());
        verify(wallets).findById(wallet.getId());
    }

    @Test
    void returnsNotFoundWhenAuthenticatedUserHasNoWallet() {
        UUID authenticatedUserId = UUID.randomUUID();
        when(walletIdCache.getWalletId(eq(authenticatedUserId), any())).thenReturn(Optional.empty());
        WalletService service = new WalletService(wallets, walletIdCache);

        assertThatThrownBy(() -> service.getWallet(authenticatedUserId))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void mapsConcurrentWalletCreationToConflict() {
        UUID authenticatedUserId = UUID.randomUUID();
        when(wallets.existsByUserId(authenticatedUserId)).thenReturn(false);
        when(wallets.saveAndFlush(any(Wallet.class))).thenThrow(new DataIntegrityViolationException("unique wallet per user"));
        WalletService service = new WalletService(wallets, walletIdCache);

        assertThatThrownBy(() -> service.createWallet(authenticatedUserId, new CreateWalletRequest("USD")))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }
}
