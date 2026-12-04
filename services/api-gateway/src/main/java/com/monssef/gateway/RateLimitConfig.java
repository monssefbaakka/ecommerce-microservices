package com.monssef.gateway;

import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.caffeine.Bucket4jCaffeine;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AsyncProxyManager;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.time.Duration;

/**
 * What the RequestRateLimiter filter of application.yml needs: where the buckets are kept, and whose bucket a
 * request takes its token from. With an AsyncProxyManager bean, the gateway creates its Bucket4jRateLimiter
 * itself; the size of each bucket is set on the route.
 */
@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    // A flood of requests from many addresses cannot fill the memory: past it, the least used buckets go
    private static final long MAX_CLIENTS = 100_000;

    /**
     * One bucket per client, in the memory of the gateway: it runs as a single instance, so no Redis to share
     * them. A restart gives everyone a full bucket again, which is fine for a limit counted in minutes.
     */
    @Bean
    public AsyncProxyManager<String> rateLimitBuckets() {
        return Bucket4jCaffeine.<String>builderFor(Caffeine.newBuilder().maximumSize(MAX_CLIENTS))
                // A bucket full again is dropped: the client would start from a full one anyway
                .expirationAfterWrite(ExpirationAfterWriteStrategy
                        .basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10)))
                .build()
                .asAsync();
    }

    /**
     * The client's IP address. Behind Caddy (prod) or the nginx of the frontend (dev), the connection comes from
     * the proxy: the client is the last X-Forwarded-For entry, the one the proxy wrote. The entries before it come
     * from the client and can say anything. Without the header, the address of the connection.
     * <p>
     * A client calling the gateway directly (port 8090, open in dev only) can choose its X-Forwarded-For, so its
     * key: in production only Caddy reaches the gateway.
     */
    @Bean
    public KeyResolver clientAddressKeyResolver() {
        XForwardedRemoteAddressResolver resolver = XForwardedRemoteAddressResolver.maxTrustedIndex(1);
        // No address: no key, and the filter refuses the request (deny-empty-key) rather than let it through
        return exchange -> Mono.justOrEmpty(resolver.resolve(exchange))
                .map(InetSocketAddress::getHostString);
    }
}
