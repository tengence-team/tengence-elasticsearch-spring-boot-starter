package com.tengence.elasticsearch.autoconfigure.compat;

import co.elastic.clients.elasticsearch.core.CountRequest;
import co.elastic.clients.elasticsearch.core.CountResponse;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.json.JsonData;
import co.elastic.clients.json.JsonpDeserializer;
import co.elastic.clients.json.JsonpMapper;
import co.elastic.clients.transport.ElasticsearchTransport;
import co.elastic.clients.transport.Endpoint;
import co.elastic.clients.transport.JsonEndpoint;
import co.elastic.clients.transport.TransportOptions;
import co.elastic.clients.transport.endpoints.DelegatingJsonEndpoint;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Transport decorator that adapts Tengence Search responses to the official
 * Elasticsearch Java client 8.x.
 *
 * <ul>
 *   <li>Normalizes {@code _search} responses: numeric {@code hits.total},
 *       missing {@code took} and missing {@code timed_out}.</li>
 *   <li>Supports {@code _count}.</li>
 *   <li>Converts error bodies into the Elasticsearch error shape.</li>
 *   <li>Rejects {@code _msearch}, which is not supported.</li>
 * </ul>
 */
public final class TengenceElasticsearchTransport implements ElasticsearchTransport {

    public static final String MSEARCH_NOT_SUPPORTED_MESSAGE =
            "Tengence Search does not support _msearch. Use individual _search requests instead.";

    private final ElasticsearchTransport delegate;
    private final String defaultIndex;
    private final boolean normalizeSearchResponse;
    private final boolean emulateCount;

    public TengenceElasticsearchTransport(ElasticsearchTransport delegate,
                                          String defaultIndex,
                                          boolean normalizeSearchResponse,
                                          boolean emulateCount) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.defaultIndex = Objects.requireNonNull(defaultIndex, "defaultIndex");
        this.normalizeSearchResponse = normalizeSearchResponse;
        this.emulateCount = emulateCount;
    }

    @Override
    public <RequestT, ResponseT, ErrorT> ResponseT performRequest(
            RequestT request,
            Endpoint<RequestT, ResponseT, ErrorT> endpoint,
            TransportOptions options) throws IOException {

        rejectMsearch(request, endpoint);
        QueryParameterSupport.rejectQ(endpoint.queryParameters(request));
        if (emulateCount && request instanceof CountRequest countRequest) {
            return cast(performCount(countRequest, options));
        }
        return delegate.performRequest(request, normalizeEndpoint(request, endpoint), options);
    }

    @Override
    public <RequestT, ResponseT, ErrorT> CompletableFuture<ResponseT> performRequestAsync(
            RequestT request,
            Endpoint<RequestT, ResponseT, ErrorT> endpoint,
            TransportOptions options) {

        rejectMsearch(request, endpoint);
        QueryParameterSupport.rejectQ(endpoint.queryParameters(request));
        if (emulateCount && request instanceof CountRequest countRequest) {
            SearchRequest searchRequest = CountEmulator.toSearchRequest(countRequest, defaultIndex);
            CompletableFuture<SearchResponse<JsonData>> future = performRequestAsync(
                    searchRequest,
                    SearchRequest.createSearchEndpoint(JsonData._DESERIALIZER),
                    options);
            return cast(future.thenApply(CountEmulator::toCountResponse));
        }
        return delegate.performRequestAsync(request, normalizeEndpoint(request, endpoint), options);
    }

    @Override
    public JsonpMapper jsonpMapper() {
        return delegate.jsonpMapper();
    }

    @Override
    public TransportOptions options() {
        return delegate.options();
    }

    @Override
    public void close() throws IOException {
        delegate.close();
    }

    private CountResponse performCount(CountRequest request, TransportOptions options) throws IOException {
        SearchRequest searchRequest = CountEmulator.toSearchRequest(request, defaultIndex);
        SearchResponse<JsonData> response = performRequest(
                searchRequest,
                SearchRequest.createSearchEndpoint(JsonData._DESERIALIZER),
                options);
        return CountEmulator.toCountResponse(response);
    }

    private <RequestT, ResponseT, ErrorT> Endpoint<RequestT, ResponseT, ErrorT> normalizeEndpoint(
            RequestT request,
            Endpoint<RequestT, ResponseT, ErrorT> endpoint) {

        if (!(endpoint instanceof JsonEndpoint<?, ?, ?>)) {
            return endpoint;
        }
        @SuppressWarnings("unchecked")
        JsonEndpoint<RequestT, ResponseT, ErrorT> jsonEndpoint =
                (JsonEndpoint<RequestT, ResponseT, ErrorT>) endpoint;

        boolean search = normalizeSearchResponse
                && endpoint.requestUrl(request).endsWith("/_search");

        return new DelegatingJsonEndpoint<>(jsonEndpoint) {
            @Override
            public Map<String, String> queryParameters(RequestT request) {
                Map<String, String> parameters = new HashMap<>(jsonEndpoint.queryParameters(request));
                if (search) {
                    parameters.put("typed_keys", "true");
                }
                return parameters;
            }

            @Override
            public JsonpDeserializer<ResponseT> responseDeserializer() {
                JsonpDeserializer<ResponseT> original = jsonEndpoint.responseDeserializer();
                return search && original != null ? new CompatibleJsonpDeserializer<>(original) : original;
            }

            @Override
            public JsonpDeserializer<ErrorT> errorDeserializer(int status) {
                JsonpDeserializer<ErrorT> original = jsonEndpoint.errorDeserializer(status);
                return original == null ? null : new ErrorResponseCompatibility.Deserializer<>(original, status);
            }
        };
    }

    private static <RequestT, ResponseT, ErrorT> void rejectMsearch(
            RequestT request,
            Endpoint<RequestT, ResponseT, ErrorT> endpoint) {
        String url = endpoint.requestUrl(request);
        if (url != null && url.endsWith("/_msearch")) {
            throw new UnsupportedOperationException(MSEARCH_NOT_SUPPORTED_MESSAGE);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }
}
