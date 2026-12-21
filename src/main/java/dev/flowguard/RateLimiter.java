package dev.flowguard;

interface RateLimiter {
    Decision acquire(String client);

    record Decision(long remaining, long retryMillis) {
        boolean allowed() {
            return retryMillis == 0;
        }
    }
}
