package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.CreateTransferRequest;
import com.finpilot.wallet.entity.LedgerEntry;
import com.finpilot.wallet.entity.OutboxEvent;
import com.finpilot.wallet.entity.Transfer;
import com.finpilot.wallet.entity.Wallet;
import com.finpilot.wallet.events.TransferCompletedEvent;
import com.finpilot.wallet.repository.LedgerEntryRepository;
import com.finpilot.wallet.repository.OutboxEventRepository;
import com.finpilot.wallet.repository.TransferRepository;
import com.finpilot.wallet.repository.WalletRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock private WalletRepository wallets;
    @Mock private WalletIdCache walletIdCache;
    @Mock private TransferRepository transfers;
    @Mock private LedgerEntryRepository ledgerEntries;
    @Mock private OutboxEventRepository outboxEvents;

    private UUID userId;
    private Wallet sender;
    private Wallet recipient;
    private TransferService service;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        sender = new Wallet(UUID.randomUUID(), userId, "USD", 1_000, 0, Instant.now());
        recipient = new Wallet(UUID.randomUUID(), UUID.randomUUID(), "USD", 250, 0, Instant.now());
        service = new TransferService(wallets, walletIdCache, transfers, ledgerEntries, outboxEvents,
                new ObjectMapper().findAndRegisterModules());
        lenient().when(walletIdCache.getWalletId(eq(userId), any())).thenReturn(Optional.of(sender.getId()));
        lenient().when(wallets.findAvailableBalanceMinor(sender.getId())).thenReturn(sender.getBalanceMinor());
    }

    @Test
    void transfersAtomicallyAndWritesBalancedSignedLedgerEntries() throws Exception {
        when(wallets.lockAllByIdInOrder(any())).thenReturn(List.of(sender, recipient));
        when(transfers.findBySenderWalletIdAndIdempotencyKey(sender.getId(), "request-1"))
                .thenReturn(Optional.empty());
        when(transfers.saveAndFlush(any(Transfer.class))).thenAnswer(call -> call.getArgument(0));
        when(ledgerEntries.saveAllAndFlush(any())).thenAnswer(call -> call.getArgument(0));

        var response = service.transfer(userId, new CreateTransferRequest(recipient.getId(), 300), "request-1");

        assertThat(sender.getBalanceMinor()).isEqualTo(700);
        assertThat(recipient.getBalanceMinor()).isEqualTo(550);
        assertThat(response.status()).isEqualTo("COMPLETED");
        ArgumentCaptor<List<LedgerEntry>> entriesCaptor = ArgumentCaptor.forClass(List.class);
        verify(ledgerEntries).saveAllAndFlush(entriesCaptor.capture());
        List<LedgerEntry> entries = entriesCaptor.getValue();
        assertThat(entries).extracting(LedgerEntry::getDeltaMinor).containsExactly(-300L, 300L);
        assertThat(entries).allSatisfy(entry -> assertThat(entry.getTransferId()).isEqualTo(response.id()));
        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEvents).save(eventCaptor.capture());
        OutboxEvent outboxEvent = eventCaptor.getValue();
        assertThat(outboxEvent.getAggregateId()).isEqualTo(response.id());
        assertThat(outboxEvent.getEventType()).isEqualTo(TransferCompletedEvent.TYPE);
        assertThat(outboxEvent.getAttemptCount()).isZero();
        assertThat(new ObjectMapper().findAndRegisterModules().readTree(outboxEvent.getPayload()).get("eventId").asText())
                .isEqualTo(outboxEvent.getId().toString());
        verify(wallets).lockAllByIdInOrder(List.of(sender.getId(), recipient.getId()));
    }

    @Test
    void returnsOriginalTransferForIdenticalRetry() {
        Transfer original = new Transfer(UUID.randomUUID(), sender.getId(), recipient.getId(),
                300, "USD", "COMPLETED", "request-1", Instant.now());
        when(transfers.findBySenderWalletIdAndIdempotencyKey(sender.getId(), "request-1"))
                .thenReturn(Optional.of(original));

        var response = service.transfer(userId, new CreateTransferRequest(recipient.getId(), 300), "request-1");

        assertThat(response.id()).isEqualTo(original.getId());
        assertThat(response.createdAt()).isEqualTo(original.getCreatedAt());
        verify(wallets, never()).lockAllByIdInOrder(any());
        verify(transfers, never()).saveAndFlush(any());
    }

    @Test
    void rejectsKeyReuseWithDifferentPayload() {
        Transfer original = new Transfer(UUID.randomUUID(), sender.getId(), recipient.getId(),
                300, "USD", "COMPLETED", "request-1", Instant.now());
        when(transfers.findBySenderWalletIdAndIdempotencyKey(sender.getId(), "request-1"))
                .thenReturn(Optional.of(original));

        assertStatus(HttpStatus.CONFLICT, () -> service.transfer(userId,
                new CreateTransferRequest(recipient.getId(), 301), "request-1"));

        verify(wallets, never()).lockAllByIdInOrder(any());
        verify(transfers, never()).saveAndFlush(any());
    }

    @Test
    void rechecksKeyAfterLockAndReturnsConcurrentTransfer() {
        Transfer original = new Transfer(UUID.randomUUID(), sender.getId(), recipient.getId(),
                300, "USD", "COMPLETED", "request-1", Instant.now());
        when(transfers.findBySenderWalletIdAndIdempotencyKey(sender.getId(), "request-1"))
                .thenReturn(Optional.empty(), Optional.of(original));
        when(wallets.lockAllByIdInOrder(any())).thenReturn(List.of(sender, recipient));

        var response = service.transfer(userId, new CreateTransferRequest(recipient.getId(), 300), "request-1");

        assertThat(response.id()).isEqualTo(original.getId());
        verify(transfers, never()).saveAndFlush(any());
        verify(ledgerEntries, never()).saveAllAndFlush(any());
    }

    @Test
    void rejectsInsufficientFunds() {
        when(wallets.lockAllByIdInOrder(any())).thenReturn(List.of(sender, recipient));
        when(transfers.findBySenderWalletIdAndIdempotencyKey(sender.getId(), "request-1"))
                .thenReturn(Optional.empty());

        assertStatus(HttpStatus.CONFLICT, () -> service.transfer(userId,
                new CreateTransferRequest(recipient.getId(), 1_001), "request-1"));

        verify(transfers, never()).saveAndFlush(any());
    }

    @Test
    void rejectsCurrencyMismatch() {
        Wallet euroWallet = new Wallet(recipient.getId(), recipient.getUserId(), "EUR", 0, 0, Instant.now());
        when(wallets.lockAllByIdInOrder(any())).thenReturn(List.of(sender, euroWallet));
        when(transfers.findBySenderWalletIdAndIdempotencyKey(sender.getId(), "request-1"))
                .thenReturn(Optional.empty());

        assertStatus(HttpStatus.CONFLICT, () -> service.transfer(userId,
                new CreateTransferRequest(euroWallet.getId(), 100), "request-1"));

        verify(transfers, never()).saveAndFlush(any());
    }

    @Test
    void rejectsBlankIdempotencyKey() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.transfer(userId,
                new CreateTransferRequest(recipient.getId(), 100), " "));
    }

    private static void assertStatus(HttpStatus expected, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(expected);
    }
}
