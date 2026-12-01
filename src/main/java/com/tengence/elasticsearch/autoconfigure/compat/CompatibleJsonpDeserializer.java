package com.tengence.elasticsearch.autoconfigure.compat;

import co.elastic.clients.json.JsonpDeserializer;
import co.elastic.clients.json.JsonpMapper;
import jakarta.json.JsonObject;
import jakarta.json.stream.JsonParser;

import java.io.StringReader;
import java.util.EnumSet;

/**
 * Wraps a response deserializer and feeds it a normalized JSON object.
 */
public final class CompatibleJsonpDeserializer<T> implements JsonpDeserializer<T> {

    private final JsonpDeserializer<T> delegate;

    public CompatibleJsonpDeserializer(JsonpDeserializer<T> delegate) {
        this.delegate = delegate;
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

        JsonObject original = parser.getObject();
        JsonObject normalized = SearchResponseCompatibility.normalize(original);

        try (JsonParser normalizedParser = mapper.jsonProvider()
                .createParser(new StringReader(normalized.toString()))) {
            return delegate.deserialize(normalizedParser, mapper);
        }
    }
}
