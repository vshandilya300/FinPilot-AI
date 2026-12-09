package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.CreateTransferRequest;
import com.finpilot.wallet.dto.TransferResponse;
import com.finpilot.wallet.dto.TransferHistoryResponse;
import com.finpilot.wallet.entity.LedgerEntry;
import com.finpilot.wallet.entity.OutboxEvent;
import com.finpilot.wallet.entity.Transfer;
import com.finpilot.wallet.entity.Wallet;
import com.finpilot.wallet.events.TransferCompletedEvent;
import com.finpilot.wallet.repository.LedgerEntryRepository;
import com.finpilot.wallet.repository.OutboxEventRepository;
import com.finpilot.wallet.repository.TransferRepository;
import com.finpilot.wallet.repository.WalletRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TransferService {

    private final WalletRepository wallets;
    private final WalletIdCache walletIdCache;
    private final TransferRepository transfers;
    private final LedgerEntryRepository ledgerEntries;
    private final OutboxEventRepository outboxEvents;
    private final ObjectMapper objectMapper;

    public TransferService(WalletRepository wallets, WalletIdCache walletIdCache, TransferRepository transfers, LedgerEntryRepository ledgerEntries,
                           OutboxEventRepository outboxEvents, ObjectMapper objectMapper) {
        this.wallets = wallets;
        this.walletIdCache = walletIdCache;
        this.transfers = transfers;
        this.ledgerEntries = ledgerEntries;
        this.outboxEvents = outboxEvents;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TransferResponse transfer(UUID authenticatedUserId, CreateTransferRequest request, String idempotencyKey) {
        String normalizedKey = validateIdempotencyKey(idempotencyKey);
        UUID senderWalletId = walletIdCache.getWalletId(authenticatedUserId,
                        () -> wallets.findWalletIdByUserId(authenticatedUserId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source wallet not found"));

        if (senderWalletId.equals(request.destinationWalletId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A wallet cannot transfer to itself");
        }
        Transfer existingTransfer = findExistingTransfer(senderWalletId, normalizedKey, request);
        if (existingTransfer != null) {
            return TransferResponse.from(existingTransfer);
        }

        List<Wallet> lockedWallets = wallets.lockAllByIdInOrder(List.of(senderWalletId, request.destinationWalletId()));
        if (lockedWallets.size() != 2) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Destination wallet not found");
        }
        Map<UUID, Wallet> walletById = new HashMap<>();
        lockedWallets.forEach(wallet -> walletById.put(wallet.getId(), wallet));
        Wallet sender = walletById.get(senderWalletId);
        Wallet recipient = walletById.get(request.destinationWalletId());

        // Another request using this sender and key may have committed while this request waited for row locks.
        existingTransfer = findExistingTransfer(senderWalletId, normalizedKey, request);
        if (existingTransfer != null) {
            return TransferResponse.from(existingTransfer);
        }

        if (!sender.getCurrency().equals(recipient.getCurrency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Wallet currencies do not match");
        }
        if (wallets.findAvailableBalanceMinor(sender.getId()) < request.amountMinor()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient funds");
        }

        Instant now = Instant.now();
        Transfer transfer = new Transfer(UUID.randomUUID(), sender.getId(), recipient.getId(),
                request.amountMinor(), sender.getCurrency(), "COMPLETED", normalizedKey, now);
        try {
            transfers.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency key has already been used");
        }

        sender.debit(request.amountMinor());
        try {
            recipient.credit(request.amountMinor());
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Recipient balance limit exceeded");
        }

        ledgerEntries.saveAllAndFlush(List.of(
                new LedgerEntry(UUID.randomUUID(), transfer.getId(), sender.getId(), -request.amountMinor(), now),
                new LedgerEntry(UUID.randomUUID(), transfer.getId(), recipient.getId(), request.amountMinor(), now)));
        UUID eventId = UUID.randomUUID();
        TransferCompletedEvent event = new TransferCompletedEvent(1, eventId, TransferCompletedEvent.TYPE, now,
                transfer.getId(), sender.getId(), recipient.getId(), request.amountMinor(), sender.getCurrency());
        try {
            outboxEvents.save(new OutboxEvent(eventId, transfer.getId(), TransferCompletedEvent.TYPE,
                    objectMapper.writeValueAsString(event), now));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize transfer completion event", exception);
        }

        return TransferResponse.from(transfer);
    }

    @Transactional(readOnly = true)
    public List<TransferHistoryResponse> recentHistory(UUID authenticatedUserId) {
        UUID walletId = walletIdCache.getWalletId(authenticatedUserId,
                        () -> wallets.findWalletIdByUserId(authenticatedUserId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet not found"));
        return transfers.findTop20BySenderWalletIdOrRecipientWalletIdOrderByCreatedAtDesc(walletId, walletId)
                .stream()
                .map(transfer -> TransferHistoryResponse.from(transfer, walletId))
                .toList();
    }

    private Transfer findExistingTransfer(UUID senderWalletId, String idempotencyKey, CreateTransferRequest request) {
        Transfer existing = transfers.findBySenderWalletIdAndIdempotencyKey(senderWalletId, idempotencyKey)
                .orElse(null);
        if (existing == null) {
            return null;
        }
        if (!existing.getRecipientWalletId().equals(request.destinationWalletId())
                || existing.getAmountMinor() != request.amountMinor()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency-Key was already used with a different transfer request");
        }
        return existing;
    }

    private static String validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key header must contain 1 to 255 characters");
        }
        return idempotencyKey.trim();
    }
}
