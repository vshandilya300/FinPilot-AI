package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.SavingsGoalRequest;
import com.finpilot.wallet.dto.SavingsGoalResponse;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class SavingsGoalService {
    private final NamedParameterJdbcTemplate jdbc;
    private final WalletIdCache walletIdCache;

    public SavingsGoalService(NamedParameterJdbcTemplate jdbc, WalletIdCache walletIdCache) {
        this.jdbc = jdbc;
        this.walletIdCache = walletIdCache;
    }

    @Transactional(readOnly = true)
    public List<SavingsGoalResponse> list(UUID userId) {
        UUID walletId = walletId(userId);
        return jdbc.query("""
                SELECT id,name,target_minor,allocated_minor,currency,status,created_at,target_date
                FROM savings_goals WHERE owner_user_id=:user AND wallet_id=:wallet AND status='ACTIVE'
                ORDER BY created_at DESC,id DESC
                """, new MapSqlParameterSource().addValue("user", userId).addValue("wallet", walletId),
                (rs, row) -> goal(rs.getObject("id", UUID.class), rs.getString("name"), rs.getLong("target_minor"),
                        rs.getLong("allocated_minor"), rs.getString("currency"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(), rs.getObject("target_date", LocalDate.class)));
    }

    @Transactional
    public SavingsGoalResponse create(UUID userId, SavingsGoalRequest request) {
        UUID wallet = walletId(userId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", new MapSqlParameterSource("wallet", wallet), (rs, row) -> rs.getObject(1, UUID.class));
        String currency = jdbc.queryForObject("SELECT currency FROM wallets WHERE id=:wallet", new MapSqlParameterSource("wallet", wallet), String.class);
        if (!currency.equals(request.currency())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Goal currency must match your wallet");
        String name = request.name().trim();
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO savings_goals(id,owner_user_id,wallet_id,name,target_minor,currency,target_date) VALUES(:id,:user,:wallet,:name,:target,:currency,:targetDate)",
                    new MapSqlParameterSource().addValue("id", id).addValue("user", userId).addValue("wallet", wallet)
                            .addValue("name", name).addValue("target", request.targetMinor()).addValue("currency", request.currency())
                            .addValue("targetDate", request.targetDate()));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A goal with this name already exists");
        }
        return get(userId, id);
    }

    @Transactional
    public SavingsGoalResponse contribute(UUID userId, UUID goalId, long amountMinor, String idempotencyKey) {
        return changeAllocation(userId, goalId, amountMinor, idempotencyKey, true);
    }

    @Transactional
    public SavingsGoalResponse release(UUID userId, UUID goalId, long amountMinor, String idempotencyKey) {
        return changeAllocation(userId, goalId, amountMinor, idempotencyKey, false);
    }

    private SavingsGoalResponse changeAllocation(UUID userId, UUID goalId, long amountMinor, String key, boolean contribute) {
        if (amountMinor <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount must be greater than zero");
        String idem = validateKey(key);
        UUID wallet = walletId(userId);
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("wallet", wallet).addValue("user", userId).addValue("goal", goalId);
        jdbc.query("SELECT id FROM wallets WHERE id=:wallet FOR UPDATE", params, (rs, row) -> rs.getObject(1, UUID.class));
        List<SavingsGoalResponse> goals = jdbc.query("""
                SELECT id,name,target_minor,allocated_minor,currency,status,created_at,target_date
                FROM savings_goals WHERE id=:goal AND owner_user_id=:user AND wallet_id=:wallet AND status='ACTIVE' FOR UPDATE
                """, params, (rs, row) -> goal(rs.getObject("id", UUID.class), rs.getString("name"), rs.getLong("target_minor"),
                rs.getLong("allocated_minor"), rs.getString("currency"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(), rs.getObject("target_date", LocalDate.class)));
        if (goals.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings goal not found");
        SavingsGoalResponse current = goals.getFirst();
        String type = contribute ? "CONTRIBUTE" : "RELEASE";
        List<Long> prior = jdbc.query("SELECT amount_minor FROM savings_goal_events WHERE goal_id=:goal AND event_type=:type AND idempotency_key=:key",
                new MapSqlParameterSource().addValue("goal", goalId).addValue("type", type).addValue("key", idem),
                (rs, row) -> rs.getLong(1));
        if (!prior.isEmpty()) {
            if (prior.getFirst() != amountMinor) throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key was reused with a different amount");
            return current;
        }
        if (contribute) {
            Long available = jdbc.queryForObject("""
                    SELECT w.balance_minor
                      - COALESCE((SELECT SUM(h.amount_minor) FROM wallet_holds h WHERE h.wallet_id=w.id AND h.status='ACTIVE'),0)
                      - COALESCE((SELECT SUM(g.allocated_minor) FROM savings_goals g WHERE g.wallet_id=w.id AND g.status='ACTIVE'),0)
                    FROM wallets w WHERE w.id=:wallet
                    """, params, Long.class);
            if (available == null || available < amountMinor) throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient available funds for this goal");
            if (current.targetMinor() - current.allocatedMinor() < amountMinor) throw new ResponseStatusException(HttpStatus.CONFLICT, "Contribution exceeds the remaining goal target");
        } else if (current.allocatedMinor() < amountMinor) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Release exceeds the amount allocated to this goal");
        }
        Instant now = Instant.now();
        jdbc.update("INSERT INTO savings_goal_events(id,goal_id,event_type,amount_minor,idempotency_key,created_at) VALUES(:id,:goal,:type,:amount,:key,:now)",
                new MapSqlParameterSource().addValue("id", UUID.randomUUID()).addValue("goal", goalId).addValue("type", type)
                        .addValue("amount", amountMinor).addValue("key", idem).addValue("now", Timestamp.from(now)));
        long delta = contribute ? amountMinor : -amountMinor;
        jdbc.update("UPDATE savings_goals SET allocated_minor=allocated_minor+:delta,updated_at=:now WHERE id=:goal",
                new MapSqlParameterSource().addValue("delta", delta).addValue("now", Timestamp.from(now)).addValue("goal", goalId));
        jdbc.update("UPDATE wallets SET version=version+1 WHERE id=:wallet", params);
        return get(userId, goalId);
    }

    private SavingsGoalResponse get(UUID userId, UUID goalId) {
        UUID wallet = walletId(userId);
        return jdbc.query("SELECT id,name,target_minor,allocated_minor,currency,status,created_at,target_date FROM savings_goals WHERE id=:goal AND owner_user_id=:user AND wallet_id=:wallet",
                new MapSqlParameterSource().addValue("goal", goalId).addValue("user", userId).addValue("wallet", wallet),
                (rs, row) -> goal(rs.getObject("id", UUID.class), rs.getString("name"), rs.getLong("target_minor"),
                        rs.getLong("allocated_minor"), rs.getString("currency"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(), rs.getObject("target_date", LocalDate.class)))
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Savings goal not found"));
    }

    private UUID walletId(UUID userId) {
        return walletIdCache.getWalletId(userId, () -> jdbc.query("SELECT id FROM wallets WHERE user_id=:user",
                new MapSqlParameterSource("user", userId), (rs, row) -> rs.getObject(1, UUID.class)).stream().findFirst())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet not found"));
    }

    private static SavingsGoalResponse goal(UUID id, String name, long target, long allocated, String currency, String status, Instant created, LocalDate targetDate) {
        return new SavingsGoalResponse(id, name, target, allocated, target - allocated, currency, status, created, targetDate);
    }

    private static String validateKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 255) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header must contain 1 to 255 characters");
        return key.trim();
    }
}
