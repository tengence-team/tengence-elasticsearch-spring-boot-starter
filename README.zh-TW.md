# 通智 Elasticsearch Spring Boot Starter

[English](README.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md)

在 Spring Boot 應用程式中使用官方 Elasticsearch Java Client 存取**通智搜尋**。

如果使用官方 OpenSearch Java Client，請參閱 [通智 OpenSearch Spring Boot Starter](https://github.com/tengence-team/tengence-opensearch-spring-boot-starter)。兩套 Starter 的能力邊界與設定口徑一致。

Starter 負責設定用戶端、調適服務的回應與錯誤結構，並支援 `_count`；你只需要提供服務位址與應用程式 API Key。

**1.1.1** 版本支援唯讀檢索：

- `_search`
- `_count`

1.1.1 **不支援** `_msearch`，詳見[限制](#限制)。

## Starter 做了什麼

- 基於 `elasticsearch-java` 8.18.8 自動設定官方 `co.elastic.clients.elasticsearch.ElasticsearchClient`。
- 預設位址為 `https://api.tengence.com/v1/search`。
- 在每個請求上加入 `Authorization: Bearer <key>`。
- 使用要求的 `/v1/search` 路徑前綴。
- 將 Elasticsearch 專用媒體類型改寫為 `application/json`。
- 補充官方 8.x 用戶端強制驗證的 `X-Elastic-Product: Elasticsearch` 回應標頭。
- 將 OpenSearch 1.x 風格的 `_search` 回應正規化為 8.x 用戶端可解析的結構：
  - 數字型 `hits.total` 轉為 `{ "value": 96, "relation": "eq" }`
  - 缺少的 `took` 補為 `0`
  - 缺少的 `timed_out` 補為 `false`
- 支援 `client.count()`。
- 將 `{code, message, data}` 錯誤體轉換為 Elasticsearch 的 `{error, status}` 結構，錯誤最終以帶類型的 `ElasticsearchException` 拋出。
- 套用連線逾時與讀取逾時。
- **不提供**寫入、刪除、索引管理等介面。

`X-Elastic-Product` 是官方 Elasticsearch 用戶端要求的相容回應標頭，由 Starter 在用戶端側補齊；後端是通智搜尋，不是 Elasticsearch 叢集。

## 環境需求

- Java 17 或更新版本
- Spring Boot 3.x
- Elasticsearch Java Client 8.18.x（Spring Boot 3.5.7 管理 8.18.8）
- 一個通智搜尋應用程式及其 API Key

在**通智主控台 → 通智搜尋 → 應用程式**中建立應用程式。API Key 依應用程式隔離，使用該 Key 的請求只會查詢該應用程式的資料。

## 安裝

Maven：

```xml
<dependency>
  <groupId>com.tengence</groupId>
  <artifactId>tengence-elasticsearch-spring-boot-starter</artifactId>
  <version>1.1.1</version>
</dependency>
```

Gradle：

```groovy
implementation 'com.tengence:tengence-elasticsearch-spring-boot-starter:1.1.1'
```

Starter 會引入 `elasticsearch-java` 8.18.8、`elasticsearch-rest-client`、Jackson 和 JSON-P 實作。

## 設定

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
```

透過環境變數傳入 Key，不要提交到程式碼倉庫：

```bash
export TENGENCE_ELASTICSEARCH_API_KEY="sk-..."
```

| 設定項 | 預設值 | 說明 |
| --- | --- | --- |
| `tengence.elasticsearch.uris` | `https://api.tengence.com/v1/search` | 通智搜尋服務位址。只支援一個位址，且路徑必須包含完整的 `/v1/search` 前綴。 |
| `tengence.elasticsearch.api-key` | 必填 | 應用程式 API Key，以 Bearer Token 傳送。 |
| `tengence.elasticsearch.connection-timeout` | `5000` | TCP 連線逾時，單位毫秒。 |
| `tengence.elasticsearch.socket-timeout` | `30000` | 讀取逾時，單位毫秒。 |
| `tengence.elasticsearch.compat.normalize-search-response` | `true` | 為 8.x 用戶端正規化 `_search` 回應。 |

以下情況會在啟動時失敗：`uris` 為空或設定了多個位址、路徑缺少 `/v1/search` 前綴、`api-key` 缺少。

請使用 `tengence.elasticsearch.*`，不要使用 Spring Boot 的 `spring.elasticsearch.*`。Starter 會建立內部底層用戶端，並暴露官方 `ElasticsearchClient` Bean。

## 第一次查詢

注入自動設定的 `ElasticsearchClient`，使用一般的強型別檢索 API，不需要任何通智相關的 import：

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

這與存取標準 Elasticsearch 叢集時的 `client.search(request, Document.class)` 完全一致。請求標頭與回應結構由 Starter 在用戶端解析前處理。

## 計數

`client.count()` 可直接呼叫：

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

計數請求可以包含 DSL `query`；省略時 Starter 會自動送出 `match_all`，與原生 Elasticsearch 的無條件計數一致。`q` 參數不支援。Starter 回傳符合文件總數。

## 索引名稱固定為 `tengence`

所有請求都使用邏輯索引 `tengence`：

```java
.index("tengence")
```

API Key 決定查詢哪個應用程式的資料。不要嘗試指定實體索引名稱或其他租戶的索引。

## 支援的請求形態

支援：

- 標準 Elasticsearch DSL 的 `query`，包括 `match_all`、`exists`、複合查詢、script 與 function_score
- `from` 和 `size`
- `sort`
- `_source`
- 聚合與 `post_filter`；Starter 會自動攜帶 `typed_keys=true`，確保官方用戶端能解析帶類型前綴的聚合鍵
- `client.search(...)`
- `client.count(...)`
- 同步與非同步用戶端

不支援：

- 寫入、更新、刪除、批次寫入和索引管理介面
- `_msearch`
- `q` URL 參數（送出前拋出 `IllegalArgumentException`）
- scroll/PIT 等其他進階檢索能力

## 回應結構

Starter 向業務程式碼呈現 8.x 相容的 `SearchResponse`：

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

說明：

- `took` 固定補為 `0`，不是真實耗時。
- `timed_out` 固定補為 `false`，回應不包含該欄位。
- 數字型 `hits.total` 會轉為帶 `"relation": "eq"` 的物件。
- 其他回應欄位原樣透傳。

## 限制

### 不支援 `_msearch`

1.1.1 在送出請求前直接拒絕 `_msearch`。

如果需要多個檢索，請逐一呼叫 `client.search(...)`，在應用程式中合併結果。

### `_count` 支援

`client.count()` 回傳符合文件總數。請求沒有 DSL `query` 時，Starter 自動使用 `match_all`。`q` URL 參數不支援。`terminate_after`、`min_score` 等計數專用參數不保證生效。

### 不接管 Spring Data 儲存庫

Spring Data Elasticsearch 的 Repository 不會使用本 Starter 建立的用戶端。Starter 提供 `ElasticsearchClient` 供顯式呼叫 `search` 與 `count`；Repository 與 `ElasticsearchOperations` 不在支援範圍。

### 唯讀

本 Starter 只面向檢索，不提供寫入、刪除、索引管理介面。這些操作不在通智搜尋 API 範圍內。

### 自訂用戶端不會被包裝

如果應用程式自己定義了 `ElasticsearchClient` Bean，Starter 會退讓，該用戶端**不會**被包裝。請移除自訂用戶端定義，讓 Starter 提供 Bean；業務程式碼仍然注入 `ElasticsearchClient` 即可。

## 錯誤處理

| 情境 | 行為 |
| --- | --- |
| API Key 缺少或無效 | 服務回傳 HTTP 401。Starter 轉換錯誤體後，用戶端拋出 `ElasticsearchException`，其中包含 `API_KEY_INVALID` 等服務錯誤碼。 |
| 搜尋或計數使用 `q` 參數 | 在送出請求前拋出 `IllegalArgumentException`。 |
| `_msearch` | 在送出請求前拋出 `UnsupportedOperationException`。 |

## 生產建議

- 將 API Key 放在密鑰管理服務或環境變數中，不要寫入程式碼倉庫。
- 每個應用程式使用獨立的 API Key，便於歸因用量。
- 將 `took = 0` 視為相容值，不要當作延遲指標。請在用戶端或服務端測量延遲。
- 業務程式碼優先使用 `client.search(...)` 和 `client.count(...)`。`client.generic()` 仍可使用，但會繞過強型別回應處理。
- 不要依賴 `_msearch`，本 Starter 不支援。
- 本 Starter 不涵蓋 Spring Data Elasticsearch Repository，只面向官方 `ElasticsearchClient` 的直接使用。

## 可執行範例

完整範例見 [tengence-elasticsearch-example](https://github.com/tengence-team/tengence-elasticsearch-example)，包含 **33 個 `/demo/documents/` 下的介面**，涵蓋全文、詞項、複合、評分、分頁、高亮和聚合查詢。這些是範例應用的路由，不是 Elasticsearch/OpenSearch 原生介面。可先從 `/demo/documents/count-all` 和 `/demo/documents/search` 開始。

控制器與服務實作見 [`DocumentSearchController.java`](https://github.com/tengence-team/tengence-elasticsearch-example/blob/main/src/main/java/com/tengence/example/document/DocumentSearchController.java) 與 [`DocumentSearchService.java`](https://github.com/tengence-team/tengence-elasticsearch-example/blob/main/src/main/java/com/tengence/example/document/DocumentSearchService.java)，業務程式碼只使用官方 Elasticsearch import。

## License

Apache License 2.0。
