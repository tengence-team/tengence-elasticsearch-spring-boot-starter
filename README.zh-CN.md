# 通智 Elasticsearch Spring Boot Starter

[English](README.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md)

在 Spring Boot 应用中用官方 Elasticsearch Java Client 访问**通智搜索**。

如果使用官方 OpenSearch Java Client，请参阅 [通智 OpenSearch Spring Boot Starter](https://github.com/tengence-team/tengence-opensearch-spring-boot-starter)。两套 Starter 的能力边界和配置口径一致。

Starter 负责配置客户端、适配网关的响应与错误结构，并模拟 `_count`；你只需要提供服务地址和应用 API Key。

**1.1.0** 版本支持只读检索：

- `_search`
- `_count`（通过 `_search size=1` 模拟）

1.1.0 **不支持** `_msearch`，详见[限制](#限制)。

## Starter 做了什么

- 基于 `elasticsearch-java` 8.18.8 自动配置官方 `co.elastic.clients.elasticsearch.ElasticsearchClient`。
- 默认地址为 `https://api.tengence.com/v1/search`。
- 在每个请求上添加 `Authorization: Bearer <key>`。
- 使用通智网关要求的 `/v1/search` 路径前缀。
- 把 Elasticsearch 专用媒体类型改写为 `application/json`，这是网关唯一接受的内容类型。
- 补充官方 8.x 客户端强制校验的 `X-Elastic-Product: Elasticsearch` 响应头。
- 把 OpenSearch 1.x 风格的 `_search` 响应归一化为 8.x 客户端可解析的结构：
  - 数字型 `hits.total` 转为 `{ "value": 96, "relation": "eq" }`
  - 缺失的 `took` 补为 `0`
  - 缺失的 `timed_out` 补为 `false`
- 用 `POST /tengence/_search` 加 `"size": 1` 模拟 `client.count()`。
- 把网关的 `{code, message, data}` 错误体转换为 Elasticsearch 的 `{error, status}` 结构，错误最终以带类型的 `ElasticsearchException` 抛出。
- 应用连接超时和读取超时。
- **不提供**写入、删除、索引管理等接口。

`X-Elastic-Product` 是官方 Elasticsearch 客户端要求的兼容响应头，由 Starter 在客户端侧补齐；后端是通智搜索，不是 Elasticsearch 集群。

## 环境要求

- Java 17 或更高版本
- Spring Boot 3.x
- Elasticsearch Java Client 8.18.x（Spring Boot 3.5.7 管理 8.18.8）
- 一个通智搜索应用及其 API Key

在**通智控制台 → 通智搜索 → 应用**中创建应用。API Key 按应用隔离，使用该 Key 的请求只会查询该应用的数据。

## 安装

Maven：

```xml
<dependency>
  <groupId>com.tengence</groupId>
  <artifactId>tengence-elasticsearch-spring-boot-starter</artifactId>
  <version>1.1.0</version>
</dependency>
```

Gradle：

```groovy
implementation 'com.tengence:tengence-elasticsearch-spring-boot-starter:1.1.0'
```

Starter 会引入 `elasticsearch-java` 8.18.8、`elasticsearch-rest-client`、Jackson 和 JSON-P 实现。

## 配置

`src/main/resources/application.yml`：

```yaml
tengence:
  elasticsearch:
    uris: https://api.tengence.com/v1/search
    api-key: ${TENGENCE_ELASTICSEARCH_API_KEY}
    connection-timeout: 5000
    socket-timeout: 30000
    compat:
      normalize-search-response: true
      emulate-count: true
```

通过环境变量传入 Key，不要提交到代码仓库：

```bash
export TENGENCE_ELASTICSEARCH_API_KEY="sk-..."
```

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `tengence.elasticsearch.uris` | `https://api.tengence.com/v1/search` | 通智搜索网关地址。只支持一个地址，且路径必须包含完整的 `/v1/search` 前缀。 |
| `tengence.elasticsearch.api-key` | 必填 | 应用 API Key，以 Bearer Token 发送。 |
| `tengence.elasticsearch.connection-timeout` | `5000` | TCP 连接超时，单位毫秒。 |
| `tengence.elasticsearch.socket-timeout` | `30000` | 读取超时，单位毫秒。 |
| `tengence.elasticsearch.compat.normalize-search-response` | `true` | 为 8.x 客户端归一化 `_search` 响应。 |
| `tengence.elasticsearch.compat.emulate-count` | `true` | 用 `_search size=1` 模拟 `_count`。 |

以下情况会在启动时失败：`uris` 为空或配置了多个地址、路径缺少 `/v1/search` 前缀、`api-key` 缺失，或者关闭了 `normalize-search-response` 却启用了 `emulate-count`。

请使用 `tengence.elasticsearch.*`，不要使用 Spring Boot 的 `spring.elasticsearch.*`。Starter 会创建内部底层客户端，并暴露官方 `ElasticsearchClient` Bean。

## 第一次查询

注入自动配置的 `ElasticsearchClient`，使用普通的强类型检索 API，不需要任何通智相关的 import：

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

这与访问标准 Elasticsearch 集群时的 `client.search(request, Document.class)` 完全一致。网关请求头和响应结构由 Starter 在客户端解析前处理。

## 计数

`client.count()` 通过 `_search size=1` 请求支持：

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

计数请求必须包含 DSL `query`。没有查询条件时会抛出：

```text
UnsupportedOperationException:
Tengence Search does not support match_all count; please provide a query.
```

`q` 参数同样会被拒绝。模拟过程只发送一次 `_search` 请求并设置 `"size": 1`，读取 `hits.total`，不会发送 `_count`。

## 索引名固定为 `tengence`

所有请求都使用逻辑索引 `tengence`：

```java
.index("tengence")
```

API Key 决定查询哪个应用的数据。不要尝试指定物理索引名或其他租户的索引。

## 支持的请求形态

支持：

- 标准 Elasticsearch DSL 的 `query`
- `from` 和 `size`
- `sort`
- `_source`
- `client.search(...)`
- `client.count(...)`
- 同步和异步客户端

不支持：

- 写入、更新、删除、批量写入和索引管理接口
- `_msearch`
- `match_all` 和 `exists` 查询（网关返回 HTTP 500）
- `q` URL 参数
- 聚合、scroll/PIT 等其他高级检索能力
- 不带 `query` 的计数

## 响应结构

Starter 向业务代码呈现 8.x 兼容的 `SearchResponse`：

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

说明：

- `took` 固定补为 `0`，不是网关的真实耗时。
- `timed_out` 固定补为 `false`，网关不返回该字段。
- 数字型 `hits.total` 会转为带 `"relation": "eq"` 的对象。
- 网关的其他字段原样透传。

## 限制

### 不支持 `_msearch`

网关没有 `POST /tengence/_msearch` 路由，会返回 HTTP 404。1.1.0 在发送请求前直接拒绝 `_msearch`，不会用多次 `_search` 模拟，因为那会改变 `_msearch` 的单请求、原子语义。

如果需要多个检索，请逐个调用 `client.search(...)`，在应用中合并结果。

### `_count` 是模拟的

`_count` 不是网关原生路由。1.1.0 会把它转换为 `_search size=1` 并读取 `hits.total`。网关不支持 `q` URL 参数，因此计数请求必须使用 DSL `query`。`terminate_after`、`min_score` 等计数专用参数不保证生效。

### 不接管 Spring Data 仓储

Spring Data Elasticsearch 的 Repository 不会使用本 Starter 创建的客户端。Starter 提供 `ElasticsearchClient` 供显式调用 `search` 和 `count`；Repository 与 `ElasticsearchOperations` 不在支持范围。

### 只读

本 Starter 只面向检索，不提供写入、删除、索引管理接口。这些操作不在通智搜索 API 范围内。

### 自定义客户端不会被包装

如果应用自己定义了 `ElasticsearchClient` Bean，Starter 会退让，该客户端**不会**被包装。请移除自定义客户端定义，让 Starter 提供 Bean；业务代码仍然注入 `ElasticsearchClient` 即可。

## 错误处理

| 场景 | 行为 |
| --- | --- |
| API Key 缺失或无效 | 网关返回 HTTP 401。Starter 转换错误体后，客户端抛出 `ElasticsearchException`，其中包含 `API_KEY_INVALID` 等网关错误码。 |
| `match_all` 查询 | 网关返回 HTTP 500 `RECALL_SEARCH_FAILED`，以 `ElasticsearchException` 抛出。 |
| 计数不带 `query` | 在发送请求前抛出 `UnsupportedOperationException`。 |
| 计数使用 `q` 参数 | 在发送请求前抛出 `UnsupportedOperationException`。 |
| `_msearch` | 在发送请求前抛出 `UnsupportedOperationException`。 |

## 生产建议

- 把 API Key 放在密钥管理服务或环境变量中，不要写入代码仓库。
- 每个应用使用独立的 API Key，便于归因用量。
- 把 `took = 0` 视为兼容值，不要当作延迟指标。请在自己的 HTTP 客户端或网关侧测量延迟。
- 业务代码优先使用 `client.search(...)` 和 `client.count(...)`。`client.generic()` 仍可使用，但会绕过强类型响应处理。
- 在网关提供原生路由前，不要依赖 `_msearch`。
- 本 Starter 不覆盖 Spring Data Elasticsearch Repository，只面向官方 `ElasticsearchClient` 的直接使用。

## 可运行示例

完整示例见 [tengence-elasticsearch-example](https://github.com/tengence-team/tengence-elasticsearch-example)，包含 `/search` 和 `/count` 两个接口，业务代码只使用官方 Elasticsearch import。

## License

Apache License 2.0。
