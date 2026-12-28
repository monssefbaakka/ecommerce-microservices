package com.monssef.paymentservice.support;

import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * The contracts between the services: the files of contracts/ at the root of the repository, each read by the
 * tests of both sides (contracts/README.md). The tests ask for all the contracts of their service, so one added
 * there without a test here fails the build.
 */
public final class Contracts {

    private static final Path FOLDER = Path.of("..", "..", "contracts"); // Maven runs the tests in the module
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Contracts() {
    }

    // The calls this service answers
    public static List<Http> answeredBy(String provider) {
        return http().filter(contract -> contract.provider().equals(provider)).toList();
    }

    // The calls this service makes
    public static List<Http> calledBy(String consumer) {
        return http().filter(contract -> contract.consumer().equals(consumer)).toList();
    }

    private static Stream<Http> http() {
        return read("http").map(file -> new Http(file.get("name").asString(), file.get("provider").asString(),
                file.get("consumer").asString(), file.at("/request/method").asString(),
                file.at("/request/url").asString(), body(file.get("request")),
                file.at("/response/status").asInt(), body(file.get("response"))));
    }

    private static String body(JsonNode message) {
        return message.has("body") ? message.get("body").toString() : null;
    }

    // requestBody and responseBody: null when there is none
    public record Http(String name, String provider, String consumer, String method, String url, String requestBody,
                       int status, String responseBody) {

        @Override
        public String toString() {
            return name; // of the parameterized test
        }
    }

    // The events this service publishes
    public static List<Event> publishedBy(String producer) {
        return events().filter(contract -> contract.producer().equals(producer)).toList();
    }

    // The events this service reads
    public static List<Event> readBy(String consumer) {
        return events().filter(contract -> contract.consumers().contains(consumer)).toList();
    }

    private static Stream<Event> events() {
        return read("events").map(file -> new Event(file.get("type").asString(), file.get("producer").asString(),
                file.get("consumers").valueStream().map(JsonNode::asString).toList(), file.get("payload")));
    }

    public record Event(String type, String producer, List<String> consumers, JsonNode payload) {

        @Override
        public String toString() {
            return type; // of the parameterized test
        }
    }

    private static Stream<JsonNode> read(String kind) {
        try (Stream<Path> files = Files.list(FOLDER.resolve(kind))) {
            return files.filter(file -> file.toString().endsWith(".json")).sorted().toList().stream()
                    .map(file -> ((ObjectNode) JSON.readTree(file.toFile()))
                            .put("name", file.getFileName().toString().replace(".json", "")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Every field of the contract with its value; the producer may send more
    public static void assertIncludes(String contract, Object published) throws Exception {
        JSONAssert.assertEquals(contract, JSON.writeValueAsString(published), JSONCompareMode.STRICT_ORDER);
    }
}
