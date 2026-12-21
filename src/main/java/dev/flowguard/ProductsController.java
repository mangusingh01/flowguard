package dev.flowguard;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProductsController {
    @GetMapping("/api/products")
    Map<String, String> products() {
        return Map.of("message", "Request successful");
    }
}
