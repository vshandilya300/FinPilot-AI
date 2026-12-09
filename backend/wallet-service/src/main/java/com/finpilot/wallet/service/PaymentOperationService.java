package com.finpilot.wallet.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finpilot.wallet.dto.FundingRequest;
import com.finpilot.wallet.dto.PaymentOperationResponse;
import com.finpilot.wallet.dto.WalletFundsResponse;
import com.finpilot.wallet.entity.OutboxEvent;
import com.finpilot.wallet.events.PaymentOperationEvent;
import com.finpilot.wallet.events.PaymentSimulationRequested;
import com.finpilot.wallet.repository.OutboxEventRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Service
public class PaymentOperationService {
    private static final long MAX_FUNDING_MINOR = 100_000_000L;
    private static final RowMapper<PaymentOperationResponse> RESPONSE = (rs, row) -> new PaymentOperationResponse(
            rs.getObject("id", UUID.class), rs.getString("kind"), rs.getLong("amount_minor"),
            rs.getString("currency"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("updated_at").toInstant(), rs.getString("provider_reference"));

    private final NamedParameterJdbcTemplate jdbc;
    private final WalletIdCache walletIdCache;
    private final ApplicationEventPublisher events;
    private final OutboxEventRepository outboxEvents;
    private final ObjectMapper objectMapper;

    public PaymentOperationService(NamedParameterJdbcTemplate jdbc, WalletIdCache walletIdCache,
                                   ApplicationEventPublisher events, OutboxEventRepository outboxEvents,
                                   ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.walletIdCache = walletIdCache;
        this.events = events;
        this.outboxEvents = outboxEvents;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PaymentOperationResponse requestFunding(UUID userId, FundingRequest request, String key) {
        String idempotencyKey = validateKey(key);
        if (request.amountMinor() > MAX_FUNDING_MINOR) throw badRequest("Amount exceeds the demo funding limit");
        UUID walletId = walletId(userId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", new MapSqlParameterSource("wallet", walletId),
                (rs, row) -> rs.getObject(1, UUID.class));
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("wallet", walletId)
                .addValue("kind", "FUNDING").addValue("key", idempotencyKey);
        List<PaymentOperationResponse> existing = jdbc.query("""
                SELECT * FROM payment_operations WHERE wallet_id=:wallet AND kind=:kind AND idempotency_key=:key FOR UPDATE
                """, params, RESPONSE);
        if (!existing.isEmpty()) {
            PaymentOperationResponse prior = existing.getFirst();
            if (prior.amountMinor() != request.amountMinor() || !prior.currency().equals(request.currency()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key was already used with different funding details");
            return prior;
        }
        String walletCurrency = jdbc.queryForObject("SELECT currency FROM wallets WHERE id=:wallet", params, String.class);
        if (!walletCurrency.equals(request.currency())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Funding currency must match your wallet");
        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        String providerReference = "sim_" + UUID.randomUUID();
        MapSqlParameterSource insert = new MapSqlParameterSource().addValue("id", id).addValue("wallet", walletId)
                .addValue("amount", request.amountMinor()).addValue("currency", request.currency())
                .addValue("provider", providerReference).addValue("key", idempotencyKey).addValue("now", Timestamp.from(now));
        jdbc.update("""
                INSERT INTO payment_operations(id,wallet_id,kind,amount_minor,currency,status,provider_reference,idempotency_key,created_at,updated_at)
                VALUES(:id,:wallet,'FUNDING',:amount,:currency,'PENDING',:provider,:key,:now,:now)
                """, insert);
        events.publishEvent(new PaymentSimulationRequested(id));
        return new PaymentOperationResponse(id, "FUNDING", request.amountMinor(), request.currency(), "PENDING", now, now, providerReference);
    }

    @Transactional(readOnly = true)
    public PaymentOperationResponse getOwned(UUID userId, UUID operationId) {
        UUID walletId = walletId(userId);
        List<PaymentOperationResponse> found = jdbc.query("SELECT * FROM payment_operations WHERE id=:id AND wallet_id=:wallet",
                new MapSqlParameterSource().addValue("id", operationId).addValue("wallet", walletId), RESPONSE);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment operation not found");
        return found.getFirst();
    }

    @Transactional(readOnly = true)
    public PaymentOperationResponse getOperationForSimulation(UUID operationId) { return getById(operationId); }

    @Transactional(readOnly = true)
    public WalletFundsResponse walletFunds(UUID userId) {
        UUID walletId = walletId(userId);
        return jdbc.queryForObject("""
                SELECT w.currency,w.balance_minor,
                       COALESCE((SELECT SUM(h.amount_minor) FROM wallet_holds h WHERE h.wallet_id=w.id AND h.status='ACTIVE'),0)
                       + COALESCE((SELECT SUM(g.allocated_minor) FROM savings_goals g WHERE g.wallet_id=w.id AND g.status='ACTIVE'),0) AS reserved
                FROM wallets w WHERE w.id=:wallet
                """, new MapSqlParameterSource("wallet", walletId), (rs, row) -> {
            long balance = rs.getLong("balance_minor");
            long reserved = rs.getLong("reserved");
            return new WalletFundsResponse(walletId, rs.getString("currency"), balance, reserved, balance - reserved);
        });
    }

    @Transactional
    public void applyFundingResult(UUID operationId, boolean failed) {
        UUID wallet = operationWallet(operationId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", new MapSqlParameterSource("wallet", wallet),
                (rs, row) -> rs.getObject(1, UUID.class));
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("id", operationId);
        List<PaymentOperationResponse> operations = jdbc.query("SELECT * FROM payment_operations WHERE id=:id FOR UPDATE", p, RESPONSE);
        if (operations.isEmpty()) return;
        PaymentOperationResponse op = operations.getFirst();
        if (!"PENDING".equals(op.status())) return;
        if (failed) {
            jdbc.update("UPDATE payment_operations SET status='FAILED',updated_at=:now WHERE id=:id",
                    new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(Instant.now())));
            recordPaymentEvent(op, wallet, "FAILED");
            return;
        }
        MapSqlParameterSource walletParams = new MapSqlParameterSource().addValue("wallet", wallet);
        int changed = jdbc.update("UPDATE wallets SET balance_minor=balance_minor+:amount,version=version+1 WHERE id=:wallet AND balance_minor<=:max",
                new MapSqlParameterSource().addValue("wallet", walletParams.getValue("wallet"))
                        .addValue("amount", op.amountMinor()).addValue("max", Long.MAX_VALUE - op.amountMinor()));
        if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Wallet balance limit exceeded");
        Instant now = Instant.now();
        jdbc.update("INSERT INTO payment_journal_entries(id,operation_id,account_type,wallet_id,delta_minor,created_at) VALUES(:walletEntry,:id,'WALLET',:wallet,:amount,:now),(:clearingEntry,:id,'SIMULATED_CLEARING',NULL,:offset,:now)",
                new MapSqlParameterSource().addValue("walletEntry", UUID.randomUUID()).addValue("clearingEntry", UUID.randomUUID())
                        .addValue("id", operationId).addValue("wallet", walletParams.getValue("wallet"))
                        .addValue("amount", op.amountMinor()).addValue("offset", -op.amountMinor()).addValue("now", Timestamp.from(now)));
        jdbc.update("UPDATE payment_operations SET status='POSTED',updated_at=:now WHERE id=:id",
                new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
        recordPaymentEvent(op, wallet, "POSTED");
    }

    @Transactional
    public PaymentOperationResponse requestWithdrawal(UUID userId, FundingRequest request, String key) {
        String idempotencyKey = validateKey(key);
        if (request.amountMinor() > MAX_FUNDING_MINOR) throw badRequest("Amount exceeds the demo withdrawal limit");
        UUID walletId = walletId(userId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", new MapSqlParameterSource("wallet", walletId),
                (rs, row) -> rs.getObject(1, UUID.class));
        MapSqlParameterSource lookup = new MapSqlParameterSource().addValue("wallet", walletId).addValue("kind", "WITHDRAWAL").addValue("key", idempotencyKey);
        List<PaymentOperationResponse> existing = jdbc.query("SELECT * FROM payment_operations WHERE wallet_id=:wallet AND kind=:kind AND idempotency_key=:key FOR UPDATE", lookup, RESPONSE);
        if (!existing.isEmpty()) {
            PaymentOperationResponse prior = existing.getFirst();
            if (prior.amountMinor() != request.amountMinor() || !prior.currency().equals(request.currency()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key was already used with different withdrawal details");
            return prior;
        }
        String currency = jdbc.queryForObject("SELECT currency FROM wallets WHERE id=:wallet", lookup, String.class);
        if (!currency.equals(request.currency())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Withdrawal currency must match your wallet");
        Long available = jdbc.queryForObject("""
                SELECT w.balance_minor
                    -COALESCE((SELECT SUM(amount_minor) FROM wallet_holds WHERE wallet_id=w.id AND status='ACTIVE'),0)
                    -COALESCE((SELECT SUM(allocated_minor) FROM savings_goals WHERE wallet_id=w.id AND status='ACTIVE'),0)
                FROM wallets w WHERE w.id=:wallet
                """, lookup, Long.class);
        if (available == null || available < request.amountMinor()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient available funds");
        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        String providerReference = "sim_" + UUID.randomUUID();
        MapSqlParameterSource insert = new MapSqlParameterSource().addValue("id", id).addValue("wallet", walletId)
                .addValue("amount", request.amountMinor()).addValue("currency", request.currency())
                .addValue("provider", providerReference).addValue("key", idempotencyKey).addValue("now", Timestamp.from(now));
        jdbc.update("INSERT INTO payment_operations(id,wallet_id,kind,amount_minor,currency,status,provider_reference,idempotency_key,created_at,updated_at) VALUES(:id,:wallet,'WITHDRAWAL',:amount,:currency,'HELD',:provider,:key,:now,:now)", insert);
        jdbc.update("INSERT INTO wallet_holds(id,operation_id,wallet_id,amount_minor,status,created_at,updated_at) VALUES(:hold,:id,:wallet,:amount,'ACTIVE',:now,:now)",
                new MapSqlParameterSource().addValue("hold", UUID.randomUUID()).addValue("id", id).addValue("wallet", walletId)
                        .addValue("amount", request.amountMinor()).addValue("now", Timestamp.from(now)));
        events.publishEvent(new PaymentSimulationRequested(id));
        return new PaymentOperationResponse(id, "WITHDRAWAL", request.amountMinor(), request.currency(), "HELD", now, now, providerReference);
    }

    @Transactional
    public PaymentOperationResponse applyProviderResult(UUID operationId, String outcome) {
        UUID wallet = operationWallet(operationId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", new MapSqlParameterSource("wallet", wallet),
                (rs, row) -> rs.getObject(1, UUID.class));
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("id", operationId);
        List<PaymentOperationResponse> operations = jdbc.query("SELECT * FROM payment_operations WHERE id=:id FOR UPDATE", p, RESPONSE);
        if (operations.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment operation not found");
        PaymentOperationResponse op = operations.getFirst();
        Instant now = Instant.now();
        if ("FUNDING".equals(op.kind())) {
            if ("timeout".equalsIgnoreCase(outcome)) return op;
            applyFundingResult(operationId, "failure".equalsIgnoreCase(outcome));
            return getById(operationId);
        }
        if (!"HELD".equals(op.status()) && !"PENDING_REVIEW".equals(op.status())) return op;
        if ("timeout".equalsIgnoreCase(outcome)) {
            jdbc.update("UPDATE payment_operations SET status='PENDING_REVIEW',updated_at=:now WHERE id=:id",
                    new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
            return getById(operationId);
        }
        if ("failure".equalsIgnoreCase(outcome)) {
            jdbc.update("UPDATE wallet_holds SET status='RELEASED',updated_at=:now WHERE operation_id=:id AND status='ACTIVE'",
                    new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
            jdbc.update("UPDATE payment_operations SET status='FAILED',updated_at=:now WHERE id=:id",
                    new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
            recordPaymentEvent(op, wallet, "FAILED");
            return getById(operationId);
        }
        int changed = jdbc.update("UPDATE wallets SET balance_minor=balance_minor-:amount,version=version+1 WHERE id=:wallet AND balance_minor>=:amount",
                new MapSqlParameterSource().addValue("wallet", wallet).addValue("amount", op.amountMinor()));
        if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Reserved withdrawal funds are no longer available");
        jdbc.update("UPDATE wallet_holds SET status='SETTLED',updated_at=:now WHERE operation_id=:id AND status='ACTIVE'",
                new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
        jdbc.update("INSERT INTO payment_journal_entries(id,operation_id,account_type,wallet_id,delta_minor,created_at) VALUES(:walletEntry,:id,'WALLET',:wallet,:debit,:now),(:clearingEntry,:id,'SIMULATED_CLEARING',NULL,:credit,:now)",
                new MapSqlParameterSource().addValue("walletEntry", UUID.randomUUID()).addValue("clearingEntry", UUID.randomUUID())
                        .addValue("id", operationId).addValue("wallet", wallet).addValue("debit", -op.amountMinor())
                        .addValue("credit", op.amountMinor()).addValue("now", Timestamp.from(now)));
        jdbc.update("UPDATE payment_operations SET status='SETTLED',updated_at=:now WHERE id=:id",
                new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
        recordPaymentEvent(op, wallet, "SETTLED");
        return getById(operationId);
    }

    @Transactional
    public PaymentOperationResponse cancelWithdrawal(UUID userId, UUID operationId) {
        UUID walletId = walletId(userId);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("id", operationId).addValue("wallet", walletId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", p, (rs, row) -> rs.getObject(1, UUID.class));
        List<PaymentOperationResponse> found = jdbc.query("SELECT * FROM payment_operations WHERE id=:id AND wallet_id=:wallet FOR UPDATE", p, RESPONSE);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment operation not found");
        PaymentOperationResponse op = found.getFirst();
        if (!"WITHDRAWAL".equals(op.kind()) || (!"HELD".equals(op.status()) && !"PENDING_REVIEW".equals(op.status())))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This withdrawal can no longer be cancelled");
        Instant now = Instant.now();
        jdbc.update("UPDATE wallet_holds SET status='RELEASED',updated_at=:now WHERE operation_id=:id AND status='ACTIVE'",
                new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
        jdbc.update("UPDATE payment_operations SET status='CANCELLED',updated_at=:now WHERE id=:id",
                new MapSqlParameterSource().addValue("id", operationId).addValue("now", Timestamp.from(now)));
        recordPaymentEvent(op, walletId, "CANCELLED");
        return getById(operationId);
    }

    private void recordPaymentEvent(PaymentOperationResponse op, UUID walletId, String status) {
        UUID eventId = UUID.randomUUID();
        String type = "POSTED".equals(status) || "SETTLED".equals(status)
                ? PaymentOperationEvent.COMPLETED : PaymentOperationEvent.FAILED;
        PaymentOperationEvent event = new PaymentOperationEvent(1, eventId, type, Instant.now(), op.id(), walletId,
                op.kind(), status, op.amountMinor(), op.currency());
        try {
            outboxEvents.save(new OutboxEvent(eventId, op.id(), type, objectMapper.writeValueAsString(event), Instant.now()));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize payment operation event", exception);
        }
    }

    private PaymentOperationResponse getById(UUID id) {
        return jdbc.queryForObject("SELECT * FROM payment_operations WHERE id=:id", new MapSqlParameterSource("id", id), RESPONSE);
    }

    private UUID operationWallet(UUID operationId) {
        return jdbc.queryForObject("SELECT wallet_id FROM payment_operations WHERE id=:id", new MapSqlParameterSource("id", operationId), UUID.class);
    }

    private UUID walletId(UUID userId) {
        return walletIdCache.getWalletId(userId, () -> jdbc.query("SELECT id FROM wallets WHERE user_id=:user",
                new MapSqlParameterSource("user", userId), (rs, row) -> rs.getObject(1, UUID.class)).stream().findFirst())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet not found"));
    }

    private static String validateKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 255)
            throw badRequest("Idempotency-Key header must contain 1 to 255 characters");
        return key.trim();
    }

    private static ResponseStatusException badRequest(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
