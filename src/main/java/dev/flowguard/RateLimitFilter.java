package dev.flowguard;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
final class RateLimitFilter extends OncePerRequestFilter {
    private static final Pattern CLIENT_ID = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private final RateLimiter limiter;
    private final Bucket bucket;
    private final ObjectMapper json;

    RateLimitFilter(RateLimiter limiter, Bucket bucket, ObjectMapper json) {
        this.limiter = limiter;
        this.bucket = bucket;
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Spring MVC also routes HEAD to a matching GET handler.
        return !"/api/products".equals(request.getServletPath())
                || !("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String client = request.getHeader("X-Client-Id");
        if (client == null || !CLIENT_ID.matcher(client).matches()) {
            reject(response, 400, Map.of("error", "invalid_client"));
            return;
        }

        RateLimiter.Decision decision;
        try {
            decision = limiter.acquire(client);
        } catch (DataAccessException ex) {
            reject(response, 503, Map.of("error", "limiter_unavailable"));
            return;
        }

        response.setHeader("X-RateLimit-Limit", String.valueOf(bucket.capacity()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
        if (!decision.allowed()) {
            long seconds = Math.ceilDiv(decision.retryMillis(), 1000L);
            response.setHeader("Retry-After", String.valueOf(seconds));
            reject(response, 429, Map.of("error", "rate_limit_exceeded", "retry_after", seconds));
            return;
        }

        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, int status, Map<String, ?> body) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), body);
    }
}
