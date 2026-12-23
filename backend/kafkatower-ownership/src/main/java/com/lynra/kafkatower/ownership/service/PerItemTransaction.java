package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.view.ItemResult;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Runs one item of a bulk operation in its own transaction, so a refused item leaves the others untouched. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class PerItemTransaction {

    private final TransactionTemplate transaction;

    public PerItemTransaction(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public ItemResult run(Long requestId, String cluster, String topic, Runnable work) {
        try {
            transaction.executeWithoutResult(status -> work.run());
            return ItemResult.ok(requestId, cluster, topic);
        } catch (ResponseStatusException refusal) {
            return ItemResult.failed(requestId, cluster, topic, refusal.getReason());
        }
    }
}
