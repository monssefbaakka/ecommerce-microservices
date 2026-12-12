package com.monssef.hrsyncservice.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.time.Duration;

/**
 * The reference data of SAP (SapReferenceData) in Redis. Plain strings, readable with redis-cli
 * (GET "hr-sync::sap-departments::FIN"), each key gone after the time to live: a department renamed in SAP is seen
 * an hour later at the latest.
 * Redis is a shortcut, never a dependency: when it is down, the names are read from SAP and the import goes on.
 */
@Slf4j
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    // Picked up by the RedisCacheManager of Spring Boot as the configuration of every cache
    @Bean
    RedisCacheConfiguration redisCacheConfiguration(@Value("${sap.reference-cache-ttl}") Duration timeToLive) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(timeToLive)
                .prefixCacheNameWith("hr-sync::")
                .serializeValuesWith(SerializationPair.fromSerializer(RedisSerializer.string()))
                .disableCachingNullValues();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Cache {} not read for {}, asked to SAP: {}", cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
                log.warn("Cache {} not written for {}: {}", cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Cache {} not cleared for {}: {}", cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheClearError(RuntimeException exception, Cache cache) {
                log.warn("Cache {} not cleared: {}", cache.getName(), exception.getMessage());
            }
        };
    }
}
