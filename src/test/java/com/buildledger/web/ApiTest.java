package com.buildledger.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.buildledger.App;
import com.buildledger.TestSupport;
import com.buildledger.common.Database;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Sends real HTTP requests to a running copy of the API. */
class ApiTest {

    private static final URI ANY_FREE_PORT = URI.create("http://localhost:0/");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private static HttpServer server;

    @BeforeAll
    static void startApi() {
        server = App.start(TestSupport.database(), ANY_FREE_PORT);
    }

    @AfterAll
    static void stopApi() {
        server.stop(0);
    }

    // --- The main story ---

    @Test
    void approvedChangeOrderUpdatesTheBudget() throws Exception {
        String project = newProject();

        var created = send("POST", project + "/change-orders", "maria",
                "{\"description\": \"Extend loading dock\", \"amount\": 5000.50}");
        assertEquals(201, created.statusCode());
        String order = created.headers().firstValue("Location").orElseThrow();
        assertEquals("DRAFT", json(created).get("status").asText());
        assertEquals("maria", json(created).get("requestedBy").asText());
        OffsetDateTime.parse(json(created).get("createdAt").asText());

        assertEquals("SUBMITTED", json(send("POST", order + "/submit", "maria", null))
                .get("status").asText());
        assertEquals("APPROVED", json(send("POST", order + "/approve", "sam", null))
                .get("status").asText());

        assertEquals("APPROVED", json(send("GET", order, null, null)).get("status").asText());
        // Checks the raw text, so a missing cent or zero would show up.
        assertTrue(send("GET", project, null, null).body().contains("\"currentBudget\":105000.50"));
        var history = json(send("GET", order + "/history", null, null));
        assertEquals(2, history.size());
        assertEquals("sam", history.get(1).get("changedBy").asText());
        assertEquals(1, json(send("GET", project + "/change-orders", null, null)).size());
    }

    @Test
    void draftCanBeEditedAndRejected() throws Exception {
        String order = newOrder("5000");

        var edited = send("PUT", order, "maria", "{\"description\": \"Bigger\", \"amount\": -60}");
        assertEquals(200, edited.statusCode());
        assertEquals("Bigger", json(edited).get("description").asText());
        assertEquals(0, new BigDecimal("-60").compareTo(json(edited).get("amount").decimalValue()));

        send("POST", order + "/submit", "maria", null);
        assertEquals("REJECTED", json(send("POST", order + "/reject", "dana", null))
                .get("status").asText());
    }

    @Test
    void projectsCanBeListed() throws Exception {
        var projects = send("GET", "/projects", null, null);

        assertEquals(200, projects.statusCode());
        assertTrue(projects.body().contains("Lakeside Warehouse"));
    }

    @Test
    void onlyOneOfTwoSimultaneousApprovalsSucceeds() throws Exception {
        String order = newOrder("100");
        send("POST", order + "/submit", "maria", null);

        var responses = Stream.of("sam", "dana")
                .map(user -> HTTP.sendAsync(request("POST", order + "/approve", user, null),
                        BodyHandlers.ofString()))
                .toList();

        assertEquals(List.of(200, 409), responses.stream()
                .map(response -> response.join().statusCode()).sorted().toList());
        assertEquals(2, json(send("GET", order + "/history", null, null)).size());
    }

    // --- Refused requests ---

    @Test
    void brokenRulesGiveAClearError() throws Exception {
        String order = newOrder("10000.01");

        assertError(409, "The change order's current status doesn't allow this",
                send("POST", order + "/approve", "dana", null));
        assertError(403, "Only the person who created this change order can edit or submit it",
                send("POST", order + "/submit", "sam", null));
        send("POST", order + "/submit", "maria", null);
        assertError(403, "You can't approve or reject your own change order",
                send("POST", order + "/approve", "maria", null));
        assertError(403, "The amount is above your approval limit",
                send("POST", order + "/approve", "sam", null));
        assertError(403, "We don't recognize that user", send("POST", order + "/approve", "nobody", null));
    }

    @Test
    void actionsNeedTheUserHeader() throws Exception {
        String project = newProject();
        String order = newOrder("100");
        String details = "{\"description\": \"Door\", \"amount\": 1}";
        String message = "The X-Demo-User header is required";

        assertError(400, message, send("POST", project + "/change-orders", null, details));
        assertError(400, message, send("PUT", order, null, details));
        for (String action : List.of("submit", "approve", "reject")) {
            assertError(400, message, send("POST", order + "/" + action, null, null));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "{\"originalBudget\": 5}                   | name is required",
        "{\"name\": \"A\", \"originalBudget\": 0}  | originalBudget must be more than zero",
        "{\"name\": \"A\", \"originalBudget\": 1.001} | originalBudget can have at most 2 decimal places",
        "{\"name\": \"A\", \"originalBudget\": 1e999} | originalBudget is too large",
        "null                                      | A JSON request body is required"
    })
    void badValuesAreExplained(String body, String message) throws Exception {
        assertError(400, message, send("POST", "/projects", null, body));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{not json",
        "[]",
        "{\"name\": \"A\", \"originalBudget\": \"lots\"}",
        "{\"name\": \"A\", \"originalBudget\": 5, \"approvedChanges\": 1000}"
    })
    void unreadableBodiesAreRefusedWithoutInternalDetails(String body) throws Exception {
        assertError(400, "The request body isn't valid for this request",
                send("POST", "/projects", null, body));
    }

    @Test
    void emptyBodyIsRefused() throws Exception {
        assertEquals(400, send("POST", "/projects", null, "").statusCode());
    }

    @Test
    void missingThingsAreNotFound() throws Exception {
        assertError(404, "Project not found", send("GET", "/projects/0", null, null));
        assertError(404, "Change order not found", send("GET", "/change-orders/0", null, null));
        assertError(404, "Not Found", send("GET", "/projects/abc", null, null));
        assertError(404, "Not Found", send("GET", "/nothing-here", null, null));
    }

    @Test
    void wrongMethodOrFormatIsRefused() throws Exception {
        assertError(405, "Method Not Allowed", send("DELETE", "/projects/1", null, null));

        var plainText = HttpRequest.newBuilder(address("/projects"))
                .header("Content-Type", "text/plain")
                .POST(BodyPublishers.ofString("hello")).build();
        assertError(415, "Unsupported Media Type", HTTP.send(plainText, BodyHandlers.ofString()));
    }

    @Test
    void unexpectedErrorsRevealNothing() throws Exception {
        var wrongPassword = new Database(System.getenv("BUILDLEDGER_DB_URL"), "wrong");
        HttpServer broken = App.start(wrongPassword, ANY_FREE_PORT);
        try {
            var address = URI.create(
                    "http://localhost:" + broken.getAddress().getPort() + "/projects");
            assertError(500, "Something went wrong",
                    HTTP.send(HttpRequest.newBuilder(address).build(), BodyHandlers.ofString()));
        } finally {
            broken.stop(0);
        }
    }

    // --- Helpers ---

    /** Creates a project with a 100,000 budget and gives its address. */
    private static String newProject() throws Exception {
        var response = send("POST", "/projects", null,
                "{\"name\": \"API test\", \"originalBudget\": 100000}");
        assertEquals(201, response.statusCode());
        return response.headers().firstValue("Location").orElseThrow();
    }

    /** Creates a draft requested by maria and gives its address. */
    private static String newOrder(String amount) throws Exception {
        var response = send("POST", newProject() + "/change-orders", "maria",
                "{\"description\": \"API test\", \"amount\": " + amount + "}");
        assertEquals(201, response.statusCode());
        return response.headers().firstValue("Location").orElseThrow();
    }

    private static HttpResponse<String> send(String method, String path, String user, String body)
            throws Exception {
        return HTTP.send(request(method, path, user, body), BodyHandlers.ofString());
    }

    private static HttpRequest request(String method, String path, String user, String body) {
        var request = HttpRequest.newBuilder(address(path));
        if (user != null) {
            request.header("X-Demo-User", user);
        }
        if (body == null) {
            return request.method(method, BodyPublishers.noBody()).build();
        }
        return request.header("Content-Type", "application/json")
                .method(method, BodyPublishers.ofString(body)).build();
    }

    private static URI address(String path) {
        return URI.create("http://localhost:" + server.getAddress().getPort()).resolve(path);
    }

    private static JsonNode json(HttpResponse<String> response) throws Exception {
        return JSON.readTree(response.body());
    }

    /** Every error must have exactly this format and nothing more. */
    private static void assertError(int status, String message, HttpResponse<String> response)
            throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals("application/json", response.headers().firstValue("Content-Type").orElse(""));
        assertEquals(JSON.valueToTree(new ApiError(status, message)), json(response));
    }
}
