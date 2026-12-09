package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.ReconciliationReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class LedgerReconciliationService {
    private static final Logger log = LoggerFactory.getLogger(LedgerReconciliationService.class);
    private final NamedParameterJdbcTemplate jdbc;
    private final Duration stuckAfter;

    public LedgerReconciliationService(NamedParameterJdbcTemplate jdbc,
                                       @Value("${app.reconciliation.stuck-after:30m}") Duration stuckAfter) {
        this.jdbc = jdbc;
        this.stuckAfter = stuckAfter;
    }

    @Scheduled(fixedDelayString = "${app.reconciliation.fixed-delay:900000}")
    @Transactional(readOnly = true)
    public ReconciliationReport reconcile() {
        long unbalancedCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM (SELECT operation_id FROM payment_journal_entries
                GROUP BY operation_id HAVING SUM(delta_minor)<>0) mismatches
                """, new MapSqlParameterSource(), Long.class);
        List<UUID> unbalanced = jdbc.query("""
                SELECT operation_id FROM payment_journal_entries
                GROUP BY operation_id HAVING SUM(delta_minor)<>0 ORDER BY operation_id LIMIT 100
                """, new MapSqlParameterSource(), (rs, row) -> rs.getObject(1, UUID.class));
        long driftCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM wallets w
                WHERE w.balance_minor <> w.opening_balance_minor
                    + COALESCE((SELECT SUM(le.delta_minor) FROM ledger_entries le WHERE le.wallet_id=w.id),0)
                    + COALESCE((SELECT SUM(pe.delta_minor) FROM payment_journal_entries pe WHERE pe.wallet_id=w.id AND pe.account_type='WALLET'),0)
                """, new MapSqlParameterSource(), Long.class);
        List<UUID> drifted = jdbc.query("""
                SELECT w.id FROM wallets w
                WHERE w.balance_minor <> w.opening_balance_minor
                    + COALESCE((SELECT SUM(le.delta_minor) FROM ledger_entries le WHERE le.wallet_id=w.id),0)
                    + COALESCE((SELECT SUM(pe.delta_minor) FROM payment_journal_entries pe WHERE pe.wallet_id=w.id AND pe.account_type='WALLET'),0)
                ORDER BY w.id LIMIT 100
                """, new MapSqlParameterSource(), (rs, row) -> rs.getObject(1, UUID.class));
        Instant cutoff = Instant.now().minus(stuckAfter);
        long stuckCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payment_operations
                WHERE status IN ('PENDING','HELD','PENDING_REVIEW') AND updated_at<:cutoff
                """, new MapSqlParameterSource("cutoff", Timestamp.from(cutoff)), Long.class);
        List<UUID> stuck = jdbc.query("""
                SELECT id FROM payment_operations
                WHERE status IN ('PENDING','HELD','PENDING_REVIEW') AND updated_at<:cutoff
                ORDER BY updated_at,id LIMIT 100
                """, new MapSqlParameterSource("cutoff", Timestamp.from(cutoff)),
                (rs, row) -> rs.getObject(1, UUID.class));
        ReconciliationReport report = new ReconciliationReport(unbalancedCount, unbalanced,
                driftCount, drifted, stuckCount, stuck);
        if (unbalancedCount == 0 && driftCount == 0 && stuckCount == 0) log.info("Wallet ledger reconciliation passed");
        else log.error("Wallet ledger reconciliation found {} unbalanced journals, {} projection drifts, and {} stuck payment operations",
                unbalancedCount, driftCount, stuckCount);
        return report;
    }
}
