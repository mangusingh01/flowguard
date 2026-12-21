package dev.flowguard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(Bucket.class)
public class FlowGuard {
    public static void main(String[] args) {
        SpringApplication.run(FlowGuard.class, args);
    }
}
