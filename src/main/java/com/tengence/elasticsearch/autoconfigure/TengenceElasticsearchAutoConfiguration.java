package com.tengence.elasticsearch.autoconfigure;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.ElasticsearchTransport;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tengence.elasticsearch.autoconfigure.compat.TengenceElasticsearchTransport;
import org.apache.http.Header;
import org.apache.http.HttpHost;
import org.apache.http.HttpResponseInterceptor;
import org.apache.http.impl.nio.client.HttpAsyncClientBuilder;
import org.apache.http.message.BasicHeader;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchRestClientAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.net.URI;

/**
 * Auto-configuration for the Tengence Search endpoint exposed through the
 * official Elasticsearch Java client.
 *
 * <p>The starter owns the low-level {@link RestClient} internally and exposes
 * only {@link ElasticsearchClient} and {@link ElasticsearchTransport}. This
 * avoids clashing with Spring Boot's own Elasticsearch auto-configuration, which
 * may also define a {@code RestClient} bean.</p>
 */
@AutoConfiguration
@ConditionalOnClass({ElasticsearchClient.class, RestClient.class})
@EnableConfigurationProperties(ElasticsearchProperties.class)
@org.springframework.boot.autoconfigure.AutoConfigureBefore({
        ElasticsearchClientAutoConfiguration.class,
        ElasticsearchRestClientAutoConfiguration.class
})
public class TengenceElasticsearchAutoConfiguration {

    private final ElasticsearchProperties properties;

    public TengenceElasticsearchAutoConfiguration(ElasticsearchProperties properties) {
        this.properties = properties;
    }

    @Bean
    @ConditionalOnMissingBean(ElasticsearchTransport.class)
    public ElasticsearchTransport tengenceElasticsearchTransport(
            ObjectProvider<ObjectMapper> objectMapperProvider) throws Exception {
        validateProperties();

        URI uri = URI.create(properties.getUris()[0]);
        String path = normalizePath(uri.getPath());
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("tengence.elasticsearch.uris 必须是合法的 HTTP(S) 地址");
        }
        int port = uri.getPort() == -1
                ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80)
                : uri.getPort();

        HttpHost httpHost = new HttpHost(host, port, uri.getScheme());
        Header authorization = new BasicHeader("Authorization", "Bearer " + properties.getApiKey());

        RestClientBuilder builder = RestClient.builder(httpHost)
                .setPathPrefix(path)
                .setDefaultHeaders(new Header[]{authorization})
                .setRequestConfigCallback(requestConfig -> requestConfig
                        .setConnectTimeout(properties.getConnectionTimeout())
                        .setSocketTimeout(properties.getSocketTimeout()))
                .setHttpClientConfigCallback(httpClient -> configureHttpClient(httpClient));

        RestClient restClient = builder.build();
        try {
            ObjectMapper objectMapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
            RestClientTransport transport = new RestClientTransport(
                    restClient, new JacksonJsonpMapper(objectMapper));
            ElasticsearchProperties.Compat compat = properties.getCompat();
            return new TengenceElasticsearchTransport(
                    transport,
                    ElasticsearchProperties.DEFAULT_INDEX,
                    compat.isNormalizeSearchResponse(),
                    compat.isEmulateCount());
        } catch (Exception e) {
            restClient.close();
            throw e;
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public ElasticsearchClient elasticsearchClient(ElasticsearchTransport transport) {
        return new ElasticsearchClient(transport);
    }

    private static HttpAsyncClientBuilder configureHttpClient(HttpAsyncClientBuilder builder) {
        return builder
                .addInterceptorLast((org.apache.http.HttpRequestInterceptor) (request, context) -> {
                    // The gateway only accepts application/json. The official
                    // Elasticsearch client sends vendor media types by default.
                    request.setHeader("Accept", "application/json");
                    request.setHeader("Content-Type", "application/json");
                })
                .addInterceptorLast((HttpResponseInterceptor) (response, context) ->
                        // The official 8.x client refuses responses without this header.
                        response.setHeader("X-Elastic-Product", "Elasticsearch"));
    }

    private void validateProperties() {
        if (properties.getUris() == null || properties.getUris().length == 0) {
            throw new IllegalArgumentException("tengence.elasticsearch.uris 不能为空");
        }
        if (properties.getUris().length != 1) {
            throw new IllegalArgumentException("tengence.elasticsearch.uris 只支持一个地址");
        }
        if (properties.getApiKey() == null || properties.getApiKey().trim().isEmpty()) {
            throw new IllegalArgumentException("tengence.elasticsearch.api-key 不能为空");
        }

        URI uri = URI.create(properties.getUris()[0]);
        String path = normalizePath(uri.getPath());
        if (!path.endsWith("/v1/search")) {
            throw new IllegalArgumentException(
                    "tengence.elasticsearch.uris 必须包含完整的 /v1/search 路径前缀，例如 "
                            + "https://api.tengence.com/v1/search");
        }

        ElasticsearchProperties.Compat compat = properties.getCompat();
        if (compat.isEmulateCount() && !compat.isNormalizeSearchResponse()) {
            throw new IllegalArgumentException(
                    "tengence.elasticsearch.compat.emulate-count 需要 normalize-search-response=true");
        }
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank() || "/".equals(path)) {
            return "";
        }
        String normalized = path;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
