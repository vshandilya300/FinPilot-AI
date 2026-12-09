package com.finpilot.wallet.repository;

import com.finpilot.wallet.entity.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {

    Optional<Wallet> findByUserId(UUID userId);

    @Query("select wallet.id from Wallet wallet where wallet.userId = :userId")
    Optional<UUID> findWalletIdByUserId(@Param("userId") UUID userId);

    boolean existsByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select wallet from Wallet wallet where wallet.id in :walletIds order by wallet.id")
    List<Wallet> lockAllByIdInOrder(@Param("walletIds") Collection<UUID> walletIds);

    @Query(value = """
            SELECT w.balance_minor
              - COALESCE((SELECT SUM(h.amount_minor) FROM wallet_holds h WHERE h.wallet_id=w.id AND h.status='ACTIVE'),0)
              - COALESCE((SELECT SUM(g.allocated_minor) FROM savings_goals g WHERE g.wallet_id=w.id AND g.status='ACTIVE'),0)
            FROM wallets w WHERE w.id=:walletId
            """, nativeQuery = true)
    long findAvailableBalanceMinor(@Param("walletId") UUID walletId);
}
