package com.tengence.elasticsearch.autoconfigure.compat;

import co.elastic.clients.json.JsonpDeserializer;
import co.elastic.clients.json.JsonpMapper;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.stream.JsonParser;

import java.io.StringReader;
import java.util.EnumSet;

/**
 * Converts the gateway's {@code {code, message, data}} error body into the
 * Elasticsearch {@code {error, status}} shape, so the official client can
 * surface a typed {@code ElasticsearchException} instead of a decode failure.
 */
public final class ErrorResponseCompatibility {

    private ErrorResponseCompatibility() {
    }

    public static JsonObject normalize(JsonObject body, int status) {
        if (body == null || body.containsKey("error")) {
            return body;
        }

        String code = body.getString("code", "UNKNOWN");
        String message = body.getString("message", "Tengence Search request failed");

        JsonObject cause = Json.createObjectBuilder()
                .add("type", code)
                .add("reason", message)
                .build();

        return Json.createObjectBuilder()
                .add("error", Json.createObjectBuilder()
                        .add("type", code)
                        .add("reason", message)
                        .add("root_cause", Json.createArrayBuilder().add(cause))
                        .build())
                .add("status", status)
                .build();
    }

    /**
     * Deserializer wrapper for error bodies.
     */
    public static final class Deserializer<T> implements JsonpDeserializer<T> {

        private final JsonpDeserializer<T> delegate;
        private final int status;

        public Deserializer(JsonpDeserializer<T> delegate, int status) {
            this.delegate = delegate;
            this.status = status;
        }

        @Override
        public EnumSet<JsonParser.Event> nativeEvents() {
            return delegate.nativeEvents();
        }

        @Override
        public EnumSet<JsonParser.Event> acceptedEvents() {
            return delegate.acceptedEvents();
        }

        @Override
        public T deserialize(JsonParser parser, JsonpMapper mapper, JsonParser.Event event) {
            if (event != JsonParser.Event.START_OBJECT) {
                return delegate.deserialize(parser, mapper, event);
            }

            JsonObject normalized = normalize(parser.getObject(), status);
            if (normalized == null) {
                return delegate.deserialize(parser, mapper, event);
            }

            try (JsonParser normalizedParser = mapper.jsonProvider()
                    .createParser(new StringReader(normalized.toString()))) {
                return delegate.deserialize(normalizedParser, mapper);
            }
        }
    }
}
