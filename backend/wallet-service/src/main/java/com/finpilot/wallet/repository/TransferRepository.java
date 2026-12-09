package com.finpilot.wallet.repository;

import com.finpilot.wallet.entity.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findBySenderWalletIdAndIdempotencyKey(UUID senderWalletId, String idempotencyKey);

    List<Transfer> findTop20BySenderWalletIdOrRecipientWalletIdOrderByCreatedAtDesc(
            UUID senderWalletId, UUID recipientWalletId);
}
