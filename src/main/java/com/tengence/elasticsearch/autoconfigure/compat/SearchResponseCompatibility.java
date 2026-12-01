package com.tengence.elasticsearch.autoconfigure.compat;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonValue;

/**
 * Normalizes the Tengence Search gateway's OpenSearch-style response into the
 * shape expected by the official Elasticsearch Java client 8.x.
 *
 * <p>The gateway returns {@code hits.total} as a number and omits
 * {@code took} and {@code timed_out}. The Elasticsearch client requires
 * {@code hits.total} to be an object and both top-level fields to be present.</p>
 */
public final class SearchResponseCompatibility {

    private SearchResponseCompatibility() {
    }

    /**
     * Returns a normalized copy of the given response object. The method is
     * idempotent: an already normalized object is returned unchanged in content.
     */
    public static JsonObject normalize(JsonObject response) {
        if (response == null) {
            return null;
        }
        return normalizeObject(response);
    }

    private static JsonObject normalizeObject(JsonObject object) {
        JsonObjectBuilder builder = Json.createObjectBuilder();
        boolean isHitsContainer = object.containsKey("hits") && object.containsKey("total");

        for (var entry : object.entrySet()) {
            String name = entry.getKey();
            JsonValue value = entry.getValue();

            if (isHitsContainer && "total".equals(name) && value instanceof JsonNumber number) {
                builder.add(name, Json.createObjectBuilder()
                        .add("value", number.longValue())
                        .add("relation", "eq")
                        .build());
            } else {
                builder.add(name, normalizeValue(value));
            }
        }

        if (object.containsKey("hits") && object.containsKey("_shards")) {
            if (!object.containsKey("took")) {
                builder.add("took", 0);
            }
            if (!object.containsKey("timed_out")) {
                builder.add("timed_out", false);
            }
        }

        return builder.build();
    }

    private static JsonValue normalizeValue(JsonValue value) {
        if (value instanceof JsonObject object) {
            return normalizeObject(object);
        }
        if (value instanceof JsonArray array) {
            JsonArrayBuilder builder = Json.createArrayBuilder();
            for (JsonValue item : array) {
                builder.add(normalizeValue(item));
            }
            return builder.build();
        }
        return value;
    }
}
