package com.lynra.kafkatower.offload.bulk;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class SliceOperation implements BulkOperation {

    private static final int DEFAULT_LIMIT = 5;

    private final ReadBudget readBudget;

    public SliceOperation(ReadBudget readBudget) {
        this.readBudget = readBudget;
    }

    @Override
    public String name() {
        return "slice";
    }

    @Override
    public boolean usesExpression() {
        return true;
    }

    @Override
    public boolean usesParameter() {
        return true;
    }

    @Override
    public BulkResult apply(List<String> items, BulkArguments arguments) {
        int offset = arguments.expressionAsInt(name(), 0, 0);
        int limit = arguments.parameterAsInt(name(), DEFAULT_LIMIT, 1);
        int from = Math.min(offset, items.size());
        int to = (int) Math.min((long) from + limit, items.size());
        return readBudget.everything(items.subList(from, to));
    }
}
