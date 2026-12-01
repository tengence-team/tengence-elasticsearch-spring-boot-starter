package com.tengence.elasticsearch.autoconfigure.compat;

import co.elastic.clients.elasticsearch._types.ShardStatistics;
import co.elastic.clients.elasticsearch.core.CountRequest;
import co.elastic.clients.elasticsearch.core.CountResponse;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.TotalHits;
import co.elastic.clients.json.JsonData;

import java.util.List;

/**
 * Converts a count request into a search request because the Tengence
 * gateway does not expose a native {@code _count} route.
 */
public final class CountEmulator {

    public static final String NO_QUERY_MESSAGE =
            "Tengence Search does not support match_all count; please provide a query.";

    public static final String Q_NOT_SUPPORTED_MESSAGE =
            "Tengence Search does not support the [q] parameter for count; use a DSL query.";

    private CountEmulator() {
    }

    /**
     * Builds the search request used to obtain the count.
     *
     * @throws UnsupportedOperationException when the count request has no query
     *                                       or uses the unsupported {@code q}
     *                                       parameter
     */
    public static SearchRequest toSearchRequest(CountRequest request, String defaultIndex) {
        if (request.q() != null) {
            throw new UnsupportedOperationException(Q_NOT_SUPPORTED_MESSAGE);
        }
        if (request.query() == null) {
            throw new UnsupportedOperationException(NO_QUERY_MESSAGE);
        }

        List<String> indices = request.index().isEmpty()
                ? List.of(defaultIndex)
                : request.index();

        return SearchRequest.of(search -> {
            search.index(indices);
            search.query(request.query());
            // The gateway ignores size=0, so size=1 is required.
            search.size(1);
            return search;
        });
    }

    /**
     * Builds a count response from the search response returned by the gateway.
     */
    public static CountResponse toCountResponse(SearchResponse<JsonData> response) {
        TotalHits total = response.hits().total();
        long count = total == null ? 0 : total.value();
        ShardStatistics shards = response.shards();

        return CountResponse.of(builder -> {
            builder.count(count);
            if (shards != null) {
                builder.shards(shards);
            }
            return builder;
        });
    }
}
