# Tengence Elasticsearch Spring Boot Starter

[English](README.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md)

Use the official Elasticsearch Java client with **Tengence Search** in a Spring Boot application.

If you use the official OpenSearch Java client, see the [Tengence OpenSearch Spring Boot Starter](https://github.com/tengence-team/tengence-opensearch-spring-boot-starter). Both starters share the same capability boundary and configuration conventions.

The starter configures the client, adapts the gateway's response and error shapes to the 8.x client, and supports `_count`. You provide the service URL and an application API key.

Version **1.1.1** supports read-only search:

- `_search`
- `_count`

`_msearch` is **not supported** in 1.1.1. See [Limits](#limits).

## What this starter does

- Auto-configures an official `co.elastic.clients.elasticsearch.ElasticsearchClient` bean using `elasticsearch-java` 8.18.8.
- Uses `https://api.tengence.com/v1/search` as the default endpoint.
- Adds the API key as `Authorization: Bearer <key>` on every request.
- Applies the `/v1/search` path prefix expected by the Tengence gateway.
- Rewrites the Elasticsearch vendor media types to `application/json`, which is the only content type the gateway accepts.
- Adds the `X-Elastic-Product: Elasticsearch` response header required by the official 8.x client.
- Normalizes `_search` responses returned in OpenSearch 1.x style:
  - numeric `hits.total` becomes `{ "value": 96, "relation": "eq" }`
  - missing `took` is filled with `0`
  - missing `timed_out` is filled with `false`
- Supports `client.count()`.
- Converts the gateway's `{code, message, data}` error body into the Elasticsearch `{error, status}` shape, so errors surface as typed `ElasticsearchException`.
- Applies connection and socket timeouts.
- Does **not** add write, delete, or index-management APIs.

The `X-Elastic-Product` header is a client-side compatibility shim required by the official Elasticsearch client. The backend is Tengence Search, not an Elasticsearch cluster.

## Requirements

- Java 17 or newer
- Spring Boot 3.x
- Elasticsearch Java client 8.18.x (Spring Boot 3.5.7 manages 8.18.8)
- A Tengence Search application and its API key

Create the application in **Tengence Console → Tengence Search → Applications**. The API key is application-scoped: requests made with the key query that application's index.

## Install

Maven:

```xml
<dependency>
  <groupId>com.tengence</groupId>
  <artifactId>tengence-elasticsearch-spring-boot-starter</artifactId>
  <version>1.1.1</version>
</dependency>
```

Gradle:

```groovy
implementation 'com.tengence:tengence-elasticsearch-spring-boot-starter:1.1.1'
```

The starter brings in `elasticsearch-java` 8.18.8, `elasticsearch-rest-client`, Jackson, and a JSON-P implementation.

## Configure

`src/main/resources/application.yml`:

```yaml
tengence:
  elasticsearch:
    uris: https://api.tengence.com/v1/search
    api-key: ${TENGENCE_ELASTICSEARCH_API_KEY}
    connection-timeout: 5000
    socket-timeout: 30000
    compat:
      normalize-search-response: true
```

Set the key from the environment. Never commit it to a repository:

```bash
export TENGENCE_ELASTICSEARCH_API_KEY="sk-..."
```

| Property | Default | Description |
| --- | --- | --- |
| `tengence.elasticsearch.uris` | `https://api.tengence.com/v1/search` | Tengence Search gateway URL. Exactly one URI is supported, and the path must contain the complete `/v1/search` prefix. |
| `tengence.elasticsearch.api-key` | required | Application API key. Sent as a Bearer token. |
| `tengence.elasticsearch.connection-timeout` | `5000` | TCP connect timeout in milliseconds. |
| `tengence.elasticsearch.socket-timeout` | `30000` | Socket/response timeout in milliseconds. |
| `tengence.elasticsearch.compat.normalize-search-response` | `true` | Normalize `_search` responses for the 8.x client. |

The starter fails at startup when `uris` is empty or contains more than one address, the path has no `/v1/search` prefix, or `api-key` is missing.

Use `tengence.elasticsearch.*`, not Spring Boot's `spring.elasticsearch.*`. The starter creates its own internal low-level client and exposes the official `ElasticsearchClient` bean.

## First query

Inject the auto-configured `ElasticsearchClient` and use the normal typed search API. No Tengence imports are needed:

```java
package com.example.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

    private static final String INDEX = "tengence";

    private final ElasticsearchClient client;

    public SearchService(ElasticsearchClient client) {
        this.client = client;
    }

    public SearchResponse<JsonNode> search(String keyword) throws Exception {
        SearchRequest request = SearchRequest.of(search -> search
                .index(INDEX)
                .query(query -> query.match(match -> match
                        .field("title.tokens")
                        .query(FieldValue.of(keyword))))
                .from(0)
                .size(10));

        return client.search(request, JsonNode.class);
    }
}
```

This is the same `client.search(request, Document.class)` call you would use against a standard Elasticsearch cluster. The starter handles the gateway request headers and response shape before the client parses it.

## Count

`client.count()` is supported directly:

```java
import co.elastic.clients.elasticsearch.core.CountRequest;
import co.elastic.clients.elasticsearch.core.CountResponse;

CountRequest request = CountRequest.of(count -> count
        .index("tengence")
        .query(query -> query.match(match -> match
                .field("title.tokens")
                .query(FieldValue.of(keyword)))));

CountResponse response = client.count(request);
long total = response.count();
```

A count request may contain a DSL `query`. When it is omitted, the starter sends `match_all`, so an unscoped count works the same way as it does against Elasticsearch. The `q` parameter is not supported. The starter returns the total number of matching documents.

## The index name is always `tengence`

All requests use the logical index `tengence`:

```java
.index("tengence")
```

The API key determines which application's data is queried. Do not try to address a physical index name or another tenant index.

## Supported request shape

Supported:

- `query` with the standard Elasticsearch DSL, including `match_all`, `exists`, compound, script and function-score queries
- `from` and `size`
- `sort`
- `_source`
- aggregations and `post_filter`; the starter sends `typed_keys=true` so the official client can parse typed aggregation keys
- `client.search(...)`
- `client.count(...)`
- synchronous and asynchronous clients

Not supported:

- index, update, delete, bulk, and index-management APIs
- `_msearch`
- the `q` URL parameter
- scroll/PIT and other advanced search features

## Response shape

The starter presents an 8.x-compatible `SearchResponse`:

```json
{
  "took": 0,
  "timed_out": false,
  "hits": {
    "total": {
      "value": 96,
      "relation": "eq"
    },
    "hits": []
  },
  "_shards": {
    "total": 16,
    "successful": 16,
    "skipped": 0,
    "failed": 0
  }
}
```

Notes:

- `took` is synthesized as `0`; it is not the gateway's real execution time.
- `timed_out` is synthesized as `false`; the gateway does not return this field.
- Numeric `hits.total` is converted to an object with `"relation": "eq"`.
- Other gateway fields are passed through.

## Limits

### `_msearch` is not supported

The gateway does not expose `POST /tengence/_msearch`; it returns HTTP 404. Starter 1.1.1 rejects `_msearch` before sending a request because the gateway does not provide that route.

If you need multiple searches, call `client.search(...)` once per query and combine the results in your application.

### `_count` support

`client.count()` returns the total number of matching documents. If the request has no DSL `query`, the starter sends `match_all`. The `q` URL parameter is not supported. Count-specific options such as `terminate_after` and `min_score` are not guaranteed to take effect.

### Spring Data repositories are out of scope

Spring Data Elasticsearch repositories are not wired to this client. The starter provides an `ElasticsearchClient` for explicit `search` and `count` calls; repository and `ElasticsearchOperations` support is out of scope.

### Read-only

This starter is for search. It does not add write, delete, or index-management endpoints. Those operations are outside the Tengence Search API.

### Custom clients are not wrapped

If your application already defines its own `ElasticsearchClient` bean, the starter backs off and that client is **not** wrapped. Remove the custom client definition and let the starter provide the bean. The application's business code can keep injecting `ElasticsearchClient`.

## Error handling

| Situation | Behavior |
| --- | --- |
| Missing or invalid API key | Gateway returns HTTP 401. The starter converts the body, and the client throws `ElasticsearchException` with the gateway code such as `API_KEY_INVALID`. |
| `q` parameter for count | Throws `UnsupportedOperationException` before sending a request. |
| `_msearch` | Throws `UnsupportedOperationException` before sending a request. |

## Production notes

- Keep the API key in a secret manager or environment variable. Do not put it in source control.
- Use one API key per application so usage can be attributed correctly.
- Treat `took = 0` as a compatibility value, not as a latency metric. Measure latency at your own HTTP client or gateway.
- Prefer `client.search(...)` and `client.count(...)` in business code. `client.generic()` still works but bypasses typed response handling.
- Do not depend on `_msearch` until a native gateway route is available.
- The starter does not cover Spring Data Elasticsearch repositories; it targets direct use of the official `ElasticsearchClient`.

## Runnable example

See [tengence-elasticsearch-example](https://github.com/tengence-team/tengence-elasticsearch-example) for a complete Spring Boot application with **33 endpoints under `/documents/`**, covering full-text, term-level, compound, scoring, pagination, highlighting and aggregation queries. Start with `/documents/count-all` and `/documents/search`.

The controller and service are in [`DocumentSearchController.java`](https://github.com/tengence-team/tengence-elasticsearch-example/blob/main/src/main/java/com/tengence/example/document/DocumentSearchController.java) and [`DocumentSearchService.java`](https://github.com/tengence-team/tengence-elasticsearch-example/blob/main/src/main/java/com/tengence/example/document/DocumentSearchService.java). The business code uses only official Elasticsearch imports.

## License

Apache License 2.0.
