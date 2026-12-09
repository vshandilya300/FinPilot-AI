package com.finpilot.wallet.service;

import com.finpilot.wallet.dto.CreateTransferRequest;
import com.finpilot.wallet.entity.Wallet;
import com.finpilot.wallet.repository.WalletRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@Profile("dev")
public class DevDemoWalletSeeder implements ApplicationRunner {

    private static final UUID ALEX_USER_ID = UUID.fromString("10000000-0000-4000-8000-000000000004");
    private static final UUID SAM_USER_ID = UUID.fromString("10000000-0000-4000-8000-000000000005");
    private static final UUID RESERVE_USER_ID = UUID.fromString("10000000-0000-4000-8000-000000000003");
    private static final long RESERVE_BALANCE_MINOR = 5_000_000;
    private static final long DEMO_BALANCE_MINOR = 100_000;

    private final WalletRepository wallets;
    private final TransferService transfers;

    public DevDemoWalletSeeder(WalletRepository wallets, TransferService transfers) {
        this.wallets = wallets;
        this.transfers = transfers;
    }

    @Override
    public void run(ApplicationArguments args) {
        Wallet reserve = findOrCreate(RESERVE_USER_ID, RESERVE_BALANCE_MINOR);
        Wallet alex = findOrCreate(ALEX_USER_ID, 0);
        Wallet sam = findOrCreate(SAM_USER_ID, 0);

        transfers.transfer(RESERVE_USER_ID,
                new CreateTransferRequest(alex.getId(), DEMO_BALANCE_MINOR), "dev-transfer-walkthrough-alex-v1");
        transfers.transfer(RESERVE_USER_ID,
                new CreateTransferRequest(sam.getId(), DEMO_BALANCE_MINOR), "dev-transfer-walkthrough-sam-v1");
    }

    private Wallet findOrCreate(UUID userId, long startingBalanceMinor) {
        return wallets.findByUserId(userId).orElseGet(() -> wallets.saveAndFlush(
                new Wallet(UUID.randomUUID(), userId, "USD", startingBalanceMinor, 0, Instant.now())));
    }
}
