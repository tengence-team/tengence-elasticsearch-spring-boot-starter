package com.tengence.elasticsearch.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the Tengence Elasticsearch-compatible endpoint.
 */
@ConfigurationProperties(prefix = "tengence.elasticsearch")
public class ElasticsearchProperties {

    /**
     * Index used by the Tengence Search gateway.
     */
    public static final String DEFAULT_INDEX = "tengence";

    /**
     * Tengence Search endpoint. The path must include the complete
     * {@code /v1/search} prefix, for example
     * {@code https://api.tengence.com/v1/search}.
     */
    private String[] uris = new String[]{"https://api.tengence.com/v1/search"};

    /**
     * API Key sent as {@code Authorization: Bearer <key>}.
     */
    private String apiKey;

    /**
     * Connection timeout in milliseconds.
     */
    private int connectionTimeout = 5000;

    /**
     * Socket timeout in milliseconds.
     */
    private int socketTimeout = 30000;

    /**
     * Compatibility switches for the gateway's response format.
     */
    private Compat compat = new Compat();

    public Compat getCompat() {
        return compat;
    }

    public void setCompat(Compat compat) {
        this.compat = compat == null ? new Compat() : compat;
    }

    public String[] getUris() {
        return uris;
    }

    public void setUris(String[] uris) {
        this.uris = uris;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public int getConnectionTimeout() {
        return connectionTimeout;
    }

    public void setConnectionTimeout(int connectionTimeout) {
        this.connectionTimeout = connectionTimeout;
    }

    public int getSocketTimeout() {
        return socketTimeout;
    }

    public void setSocketTimeout(int socketTimeout) {
        this.socketTimeout = socketTimeout;
    }

    /**
     * Compatibility layer configuration.
     */
    public static class Compat {

        /**
         * Normalize the gateway's OpenSearch-style search response into the
         * shape expected by the official Elasticsearch Java client.
         */
        private boolean normalizeSearchResponse = true;

        /**
         * Emulate {@code _count} with {@code _search size=1}.
         */
        private boolean emulateCount = true;

        public boolean isNormalizeSearchResponse() {
            return normalizeSearchResponse;
        }

        public void setNormalizeSearchResponse(boolean normalizeSearchResponse) {
            this.normalizeSearchResponse = normalizeSearchResponse;
        }

        public boolean isEmulateCount() {
            return emulateCount;
        }

        public void setEmulateCount(boolean emulateCount) {
            this.emulateCount = emulateCount;
        }
    }
}
