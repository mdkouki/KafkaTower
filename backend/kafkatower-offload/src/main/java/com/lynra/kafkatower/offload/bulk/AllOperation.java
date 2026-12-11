package com.lynra.kafkatower.offload.bulk;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class AllOperation implements BulkOperation {

    private final ReadBudget readBudget;

    public AllOperation(ReadBudget readBudget) {
        this.readBudget = readBudget;
    }

    @Override
    public String name() {
        return "all";
    }

    @Override
    public boolean usesExpression() {
        return false;
    }

    @Override
    public boolean usesParameter() {
        return false;
    }

    @Override
    public BulkResult apply(List<String> items, BulkArguments arguments) {
        return readBudget.everything(items);
    }
}
