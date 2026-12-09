package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.CreateWalletRequest;
import com.finpilot.wallet.dto.WalletResponse;
import com.finpilot.wallet.entity.Wallet;
import com.finpilot.wallet.repository.WalletRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

@Service
public class WalletService {

    private final WalletRepository wallets;
    private final WalletIdCache walletIdCache;

    public WalletService(WalletRepository wallets, WalletIdCache walletIdCache) {
        this.wallets = wallets;
        this.walletIdCache = walletIdCache;
    }

    @Transactional
    public WalletResponse createWallet(UUID authenticatedUserId, CreateWalletRequest request) {
        if (wallets.existsByUserId(authenticatedUserId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A wallet already exists for this user");
        }
        if (!Currency.getAvailableCurrencies().stream().anyMatch(currency -> currency.getCurrencyCode().equals(request.currency()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported currency code");
        }

        Wallet wallet = new Wallet(UUID.randomUUID(), authenticatedUserId, request.currency(), 0L, 0L, Instant.now());
        try {
            return WalletResponse.from(wallets.saveAndFlush(wallet));
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A wallet already exists for this user");
        }
    }

    @Transactional(readOnly = true)
    public WalletResponse getWallet(UUID authenticatedUserId) {
        UUID walletId = walletIdCache.getWalletId(authenticatedUserId,
                        () -> wallets.findWalletIdByUserId(authenticatedUserId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet not found"));
        return wallets.findById(walletId)
                .map(WalletResponse::from)
                .orElseGet(() -> {
                    walletIdCache.evict(authenticatedUserId);
                    return wallets.findWalletIdByUserId(authenticatedUserId)
                            .flatMap(wallets::findById)
                            .map(WalletResponse::from)
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet not found"));
                });
    }
}
