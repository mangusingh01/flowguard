package dev.flowguard;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bucket")
record Bucket(int capacity, int refillPerSecond) {
    Bucket {
        if (capacity < 1 || refillPerSecond < 1) {
            throw new IllegalArgumentException("Capacity and refill rate must be positive");
        }
    }
}
