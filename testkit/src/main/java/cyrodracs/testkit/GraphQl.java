package cyrodracs.testkit;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Minimal GraphQL client for expected values ("oracle"): a test asks the
 * backend what the screen should show, then checks the screen
 * (testing.md T6, T8). Not for assertions on the data itself.
 */
public final class GraphQl {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();
    private static final Gson GSON = new Gson();

    private GraphQl() {}

    /** Runs a query and returns its {@code data} object; fails on transport or GraphQL errors. */
    public static JsonObject query(String query, Map<String, Object> variables) {
        String body = GSON.toJson(Map.of("query", query, "variables", variables));
        HttpRequest req = HttpRequest.newBuilder(URI.create(UiTestConfig.backendUrl() + "/graphql"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            JsonObject json = JsonParser.parseString(res.body()).getAsJsonObject();
            if (res.statusCode() != 200 || json.has("errors")) {
                throw new AssertionError("GraphQL failed (" + res.statusCode() + "): " + res.body());
            }
            return json.getAsJsonObject("data");
        } catch (IOException e) {
            throw new AssertionError("GraphQL not reachable at " + UiTestConfig.backendUrl(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", e);
        }
    }
}
