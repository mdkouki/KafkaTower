package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The configurable limits: {@code topic-ownership.csv-max-rows} and {@code topic-ownership.aging-threshold-days}. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class OwnershipSettings {

    private final int csvMaxRows;
    private final int agingThresholdDays;

    public OwnershipSettings(
            @Value("${topic-ownership.csv-max-rows:" + OwnershipLimits.DEFAULT_CSV_MAX_ROWS + "}") int csvMaxRows,
            @Value("${topic-ownership.aging-threshold-days:" + OwnershipLimits.DEFAULT_AGING_THRESHOLD_DAYS + "}")
            int agingThresholdDays) {
        this.csvMaxRows = csvMaxRows;
        this.agingThresholdDays = agingThresholdDays;
    }

    public int csvMaxRows() {
        return csvMaxRows;
    }

    public int agingThresholdDays() {
        return agingThresholdDays;
    }
}
