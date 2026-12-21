package dev.flowguard;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "redis.test", matches = "true")
class DistributedTest {
    private ServletWebServerApplicationContext start() {
        return (ServletWebServerApplicationContext) SpringApplication.run(FlowGuard.class,
                "--server.port=0", "--server.address=127.0.0.1",
                "--bucket.capacity=5", "--bucket.refill-per-second=1");
    }

    private HttpResponse<Void> request(HttpClient http, int port, String id) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/products");
        return http.send(HttpRequest.newBuilder(uri).header("X-Client-Id", id).build(),
                HttpResponse.BodyHandlers.discarding());
    }

    @Test
    void twoServersShareOneAllowance() throws Exception {
        try (var a = start(); var b = start(); var http = HttpClient.newHttpClient();
             var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            int[] ports = {a.getWebServer().getPort(), b.getWebServer().getPort()};
            for (int port : ports) {
                assertEquals(200, request(http, port, UUID.randomUUID().toString()).statusCode());
            }
            String id = UUID.randomUUID().toString();
            var responses = new ArrayList<Future<HttpResponse<Void>>>();
            long start = System.nanoTime();
            for (int i = 0; i < 30; i++) {
                int port = ports[i % 2];
                responses.add(pool.submit(() -> request(http, port, id)));
            }
            int allowed = 0;
            for (var future : responses) {
                var response = future.get(5, TimeUnit.SECONDS);
                if (response.statusCode() == 200) {
                    allowed++;
                } else {
                    assertEquals(429, response.statusCode());
                    assertEquals("1", response.headers().firstValue("Retry-After").orElseThrow());
                }
            }
            assertTrue(System.nanoTime() - start < 1_000_000_000L, "Burst crossed refill interval");
            assertEquals(5, allowed);
            Thread.sleep(1050);
            assertEquals(200, request(http, ports[1], id).statusCode());
        }
    }
}
