package com.finpilot.wallet.dto;

import java.util.List;
import java.util.UUID;

public record ReconciliationReport(long unbalancedJournals, List<UUID> unbalancedOperationIds,
                                   long walletProjectionDrifts, List<UUID> driftedWalletIds,
                                   long stuckOperations, List<UUID> stuckOperationIds) { }
