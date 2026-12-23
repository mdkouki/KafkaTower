package com.lynra.kafkatower.config;

import com.lynra.kafkatower.model.TopicOwnershipSettings;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a bean of the optional topic ownership feature. It exists only while an admin has switched
 * the feature on ({@code topic-ownership.enabled=true}); the setting is applied by a context restart.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@ConditionalOnProperty(name = TopicOwnershipSettings.ENABLED_PROPERTY, havingValue = "true")
public @interface ConditionalOnTopicOwnershipEnabled {
}
