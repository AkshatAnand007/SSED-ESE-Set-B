package edu.lab.food;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class MenuController {

  private final JdbcTemplate jdbcTemplate;
  private final List<Map<String, Object>> menu = new CopyOnWriteArrayList<>(List.of(
      Map.of("id", 1, "name", "Margherita Pizza", "price", 249),
      Map.of("id", 2, "name", "Veg Burger", "price", 129),
      Map.of("id", 3, "name", "Pasta Alfredo", "price", 199)));

  @Autowired
  public MenuController(@Autowired(required = false) JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  @GetMapping("/menu")
  public List<Map<String, Object>> menu() {
    return menu;
  }

  @PostMapping("/orders")
  public Map<String, Object> order(@RequestBody Map<String, Object> body) {
    String orderId = "FOOD-" + System.currentTimeMillis();
    Object items = body.getOrDefault("items", List.of());
    boolean persisted = false;
    if (jdbcTemplate != null) {
      try {
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS demo_orders (id VARCHAR(64) PRIMARY KEY, payload TEXT, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        jdbcTemplate.update(
            "INSERT INTO demo_orders (id, payload) VALUES (?, ?)",
            orderId,
            String.valueOf(items));
        persisted = true;
      } catch (Exception ignored) {
        // Fallback so demo order still succeeds if DB is initializing
      }
    }
    return Map.of(
        "message", "Demo order received",
        "orderId", orderId,
        "persisted", persisted,
        "items", items);
  }

  @GetMapping("/orders")
  public List<Map<String, Object>> listOrders() {
    if (jdbcTemplate == null) {
      return List.of();
    }
    try {
      return jdbcTemplate.queryForList("SELECT id, payload, created_at FROM demo_orders ORDER BY created_at DESC LIMIT 20");
    } catch (Exception e) {
      return List.of();
    }
  }

  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "ok");
  }

  @GetMapping("/test/slow")
  public Map<String, Object> slow(@RequestParam(defaultValue = "1500") long ms) throws InterruptedException {
    Thread.sleep(Math.min(ms, 10000));
    return Map.of("status", "slow-ok", "delayMs", ms);
  }

  @GetMapping("/test/error")
  public ResponseEntity<Map<String, String>> error() {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(Map.of("error", "Simulated 500 Internal Server Error for monitoring test"));
  }
}

@RestController
class HealthController {
  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "ok");
  }
}
