package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.SavedRecipientRequest;
import com.finpilot.wallet.dto.SavedRecipientResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class SavedRecipientService {
    private final NamedParameterJdbcTemplate jdbc;
    private final WalletIdCache walletIdCache;

    public SavedRecipientService(NamedParameterJdbcTemplate jdbc, WalletIdCache walletIdCache) {
        this.jdbc = jdbc;
        this.walletIdCache = walletIdCache;
    }

    @Transactional(readOnly = true)
    public List<SavedRecipientResponse> list(UUID ownerId) {
        return jdbc.query("""
                SELECT id,recipient_wallet_id,alias,created_at FROM saved_recipients
                WHERE owner_user_id=:owner AND archived_at IS NULL ORDER BY created_at DESC,id DESC
                """, new MapSqlParameterSource("owner", ownerId), (rs, row) -> new SavedRecipientResponse(
                rs.getObject("id", UUID.class), rs.getObject("recipient_wallet_id", UUID.class), rs.getString("alias"),
                rs.getTimestamp("created_at").toInstant()));
    }

    @Transactional
    public SavedRecipientResponse save(UUID ownerId, SavedRecipientRequest request) {
        UUID sourceWallet = walletId(ownerId);
        if (sourceWallet.equals(request.recipientWalletId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot save your own wallet as a recipient");
        Integer activeRecipient = jdbc.query("""
                SELECT 1 FROM wallets w JOIN users u ON u.id=w.user_id
                WHERE w.id=:wallet AND u.status='ACTIVE'
                """, new MapSqlParameterSource("wallet", request.recipientWalletId()), (rs, row) -> rs.getInt(1))
                .stream().findFirst().orElse(null);
        if (activeRecipient == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Recipient wallet not found");
        String alias = request.alias().trim();
        if (alias.isEmpty() || alias.length() > 80) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Alias must contain 1 to 80 characters");
        UUID id = UUID.randomUUID();
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("id", id).addValue("owner", ownerId)
                .addValue("wallet", request.recipientWalletId()).addValue("alias", alias);
        return jdbc.queryForObject("""
                INSERT INTO saved_recipients(id,owner_user_id,recipient_wallet_id,alias)
                VALUES(:id,:owner,:wallet,:alias)
                ON CONFLICT(owner_user_id,recipient_wallet_id) DO UPDATE SET alias=EXCLUDED.alias,archived_at=NULL
                RETURNING id,recipient_wallet_id,alias,created_at
                """, p, (rs, row) -> new SavedRecipientResponse(rs.getObject("id", UUID.class),
                rs.getObject("recipient_wallet_id", UUID.class), rs.getString("alias"), rs.getTimestamp("created_at").toInstant()));
    }

    @Transactional
    public void remove(UUID ownerId, UUID recipientId) {
        int changed = jdbc.update("UPDATE saved_recipients SET archived_at=CURRENT_TIMESTAMP WHERE id=:id AND owner_user_id=:owner AND archived_at IS NULL",
                new MapSqlParameterSource().addValue("id", recipientId).addValue("owner", ownerId));
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Saved recipient not found");
    }

    private UUID walletId(UUID ownerId) {
        return walletIdCache.getWalletId(ownerId, () -> jdbc.query("SELECT id FROM wallets WHERE user_id=:owner",
                new MapSqlParameterSource("owner", ownerId), (rs, row) -> rs.getObject(1, UUID.class)).stream().findFirst())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Wallet not found"));
    }
}
