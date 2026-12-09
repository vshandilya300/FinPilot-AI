package com.finpilot.wallet.service;

import com.finpilot.wallet.events.PaymentSimulationRequested;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name = "app.payments.simulator.enabled", havingValue = "true", matchIfMissing = true)
public class SimulatedPaymentProvider {
    private final PaymentOperationService operations;
    private final String fundingOutcome;
    private final String payoutOutcome;
    private final long delayMs;

    public SimulatedPaymentProvider(PaymentOperationService operations,
                                    @Value("${app.payments.simulator.funding-outcome:success}") String fundingOutcome,
                                    @Value("${app.payments.simulator.payout-outcome:success}") String payoutOutcome,
                                    @Value("${app.payments.simulator.delay:250ms}") java.time.Duration delay) {
        this.operations = operations;
        this.fundingOutcome = fundingOutcome;
        this.payoutOutcome = payoutOutcome;
        this.delayMs = Math.max(0, delay.toMillis());
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void process(PaymentSimulationRequested request) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return;
        }
        var operation = operations.getOperationForSimulation(request.operationId());
        String outcome = "FUNDING".equals(operation.kind()) ? fundingOutcome : payoutOutcome;
        operations.applyProviderResult(request.operationId(), outcome);
    }
}
