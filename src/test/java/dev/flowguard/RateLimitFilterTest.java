package dev.flowguard;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;

class RateLimitFilterTest {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();
    private final ObjectMapper json = new ObjectMapper();

    private void filter(String path, String client, RateLimiter limiter) throws Exception {
        request.setMethod("GET");
        request.setServletPath(path);
        if (client != null) request.addHeader("X-Client-Id", client);
        new RateLimitFilter(limiter, new Bucket(5, 1), json).doFilter(request, response, chain);
    }

    @Test
    void lastTokenStillReachesController() throws Exception {
        filter("/api/products", "alice", id -> new RateLimiter.Decision(0, 0));
        assertSame(request, chain.getRequest());
        assertEquals("0", response.getHeader("X-RateLimit-Remaining"));
        assertEquals("5", response.getHeader("X-RateLimit-Limit"));
    }

    @Test
    void rejectedRequestStopsAndRoundsUp() throws Exception {
        filter("/api/products", "alice", id -> new RateLimiter.Decision(0, 1001));
        assertNull(chain.getRequest());
        assertEquals(429, response.getStatus());
        assertEquals("2", response.getHeader("Retry-After"));
        assertEquals(2, json.readTree(response.getContentAsString()).get("retry_after").asInt());
    }

    @Test
    void missingClientStopsBeforeRedis() throws Exception {
        filter("/api/products", null, id -> fail());
        assertEquals(400, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void unrelatedPathsSkipRedis() throws Exception {
        filter("/other", null, id -> fail());
        assertSame(request, chain.getRequest());
    }

    @Test
    void unavailableRedisStopsRequest() throws Exception {
        filter("/api/products", "alice", id -> { throw new DataAccessResourceFailureException("offline"); });
        assertEquals(503, response.getStatus());
        assertNull(chain.getRequest());
    }
}
