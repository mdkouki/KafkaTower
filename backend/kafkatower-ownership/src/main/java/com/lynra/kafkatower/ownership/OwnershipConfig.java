package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@ConditionalOnTopicOwnershipEnabled
class OwnershipConfig {

    @Bean
    @ConditionalOnMissingBean
    Clock ownershipClock() {
        return Clock.systemUTC();
    }
}
