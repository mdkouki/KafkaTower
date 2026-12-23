package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/** Runs database reads in a read-only transaction that ends before any slow call to Kafka. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class ReadTransaction {

    private final TransactionTemplate transaction;

    public ReadTransaction(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setReadOnly(true);
    }

    public <T> T call(Supplier<T> reads) {
        return transaction.execute(status -> reads.get());
    }
}
