package com.example.health;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:users;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
class HealthApplicationTests {
    @LocalServerPort int port;

    void check(String method, String suffix, String body, int expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/user" + suffix))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
        assertEquals(expected, HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    @Test
    void crud(CapturedOutput output) throws Exception {
        String body = """
                {"username":"demo","email":"demo@example.org"}
                """;
        check("POST", "", "{}", 400);
        check("POST", "", body, 200);
        check("GET", "/1", "", 200);
        check("POST", "", body, 500);
        check("PUT", "/1", body.replace("demo", "updated"), 200);
        check("DELETE", "/1", "", 204);
        check("GET", "/1", "", 404);
        for (String event : new String[]{"http_request", "user_created", "user_read", "user_updated",
                "user_deleted", "validation_failed", "user_missing", "database_error"}) {
            String level = switch (event) {
                case "validation_failed", "user_missing" -> "WARN";
                case "database_error" -> "ERROR";
                default -> "INFO";
            };
            String entry = output.getOut().lines()
                    .filter(line -> line.contains("\"event\":\"" + event + "\""))
                    .findFirst().orElseThrow(() -> new AssertionError(event));
            assertTrue(entry.contains("\"service\":\"user-service\""));
            assertTrue(entry.contains("\"level\":\"" + level + "\""));
            if (event.startsWith("user_")) assertTrue(entry.contains("\"user_id\":1"));
            if (event.equals("http_request")) {
                assertTrue(entry.contains("\"method\":\"POST\""));
                assertTrue(entry.contains("\"path\":\"/user\""));
                assertTrue(entry.contains("\"ip\":\"127.0.0.1\""));
            }
        }
    }
}
