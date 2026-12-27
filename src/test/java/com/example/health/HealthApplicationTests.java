package com.example.health;

import java.net.*;
import java.net.http.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:users;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
class HealthApplicationTests {
    @LocalServerPort int port;
    private static final String UPDATE = """
            {"firstName":"Alice","lastName":"Test","phone":"123"}
            """;

    class Client {
        final HttpClient http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        String csrf = "";

        String call(String method, String path, String body, int expected) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .header("Content-Type", path.endsWith("/login") ?
                            "application/x-www-form-urlencoded" : "application/json")
                    .header("X-CSRF-TOKEN", csrf)
                    .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, response.statusCode(), method + " " + path);
            assertFalse(response.body().contains("passwordHash"));
            assertFalse(response.body().contains("ExamplePass123"));
            return response.body();
        }

        String field(String json, String name) {
            var match = Pattern.compile("\"" + name + "\":\"?([a-zA-Z0-9_-]+)").matcher(json);
            assertTrue(match.find(), name);
            return match.group(1);
        }

        void token() throws Exception {
            csrf = field(call("GET", "/api/auth/csrf", "", 200), "token");
        }

        String register(String name) throws Exception {
            token();
            return field(call("POST", "/api/auth/register", """
                    {"username":"%s","email":"%s@example.org","password":"ExamplePass123"}
                    """.formatted(name, name), 201), "id");
        }

        void login(String name) throws Exception {
            call("POST", "/api/auth/login", "username=" + name + "&password=ExamplePass123", 204);
            token();
        }
    }

    @Test
    void sessionsAndOwnership() throws Exception {
        Client alice = new Client();
        Client bob = new Client();
        String id = alice.register("alice");
        String path = "/api/profile/" + id;
        alice.call("GET", path, "", 401);
        alice.call("PUT", path, UPDATE, 401);
        alice.call("POST", "/api/auth/login", "username=alice&password=wrong", 401);
        alice.login("alice");
        alice.csrf = "";
        alice.call("PUT", path, UPDATE, 403);
        alice.token();
        alice.call("PUT", path, UPDATE, 200);
        bob.register("bob");
        bob.login("bob");
        bob.call("GET", path, "", 403);
        bob.call("PUT", path, UPDATE.replace("Alice", "Bob"), 403);
        bob.call("GET", "/user/" + id, "", 401);
        assertEquals("Alice", alice.field(alice.call("GET", "/api/profile", "", 200), "firstName"));
        alice.call("POST", "/api/auth/logout", "", 204);
        alice.call("GET", path, "", 401);
    }
}
