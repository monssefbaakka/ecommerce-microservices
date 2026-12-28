package com.monssef.notificationservice.support;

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
}
