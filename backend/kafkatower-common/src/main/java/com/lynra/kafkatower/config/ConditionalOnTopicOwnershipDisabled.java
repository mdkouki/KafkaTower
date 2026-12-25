package com.lynra.kafkatower.config;

import com.lynra.kafkatower.model.TopicOwnershipSettings;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The counterpart of {@link ConditionalOnTopicOwnershipEnabled}: the bean exists while the feature is off. */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@ConditionalOnProperty(name = TopicOwnershipSettings.ENABLED_PROPERTY, havingValue = "false", matchIfMissing = true)
public @interface ConditionalOnTopicOwnershipDisabled {
}
