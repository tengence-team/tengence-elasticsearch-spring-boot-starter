package com.tengence.elasticsearch.autoconfigure;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.transport.ElasticsearchTransport;
import com.tengence.elasticsearch.autoconfigure.compat.TengenceElasticsearchTransport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class TengenceElasticsearchAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TengenceElasticsearchAutoConfiguration.class));

    @Test
    void createsOfficialClientAndCompatibilityTransport() {
        contextRunner
                .withPropertyValues(
                        "tengence.elasticsearch.api-key=test-key",
                        "tengence.elasticsearch.uris=https://api.tengence.com/v1/search")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ElasticsearchClient.class);
                    assertThat(context).hasSingleBean(ElasticsearchTransport.class);
                    assertThat(context.getBean(ElasticsearchTransport.class))
                            .isInstanceOf(TengenceElasticsearchTransport.class);
                });
    }

    @Test
    void failsWhenUriHasNoCompletePathPrefix() {
        contextRunner
                .withPropertyValues(
                        "tengence.elasticsearch.api-key=test-key",
                        "tengence.elasticsearch.uris=https://api.tengence.com")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWhenApiKeyIsMissing() {
        contextRunner
                .withPropertyValues("tengence.elasticsearch.uris=https://api.tengence.com/v1/search")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWhenCountIsEmulatedWithoutResponseNormalization() {
        contextRunner
                .withPropertyValues(
                        "tengence.elasticsearch.api-key=test-key",
                        "tengence.elasticsearch.uris=https://api.tengence.com/v1/search",
                        "tengence.elasticsearch.compat.normalize-search-response=false",
                        "tengence.elasticsearch.compat.emulate-count=true")
                .run(context -> assertThat(context).hasFailed());
    }
}
