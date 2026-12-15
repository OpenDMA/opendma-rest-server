package org.opendma.rest.server.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public class SearchRequest {
    
    @JsonProperty("language")
    private String language;
    
    @JsonProperty("query")
    private String query;

    public SearchRequest() {
        super();
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(Object language) {
        if (language != null && !(language instanceof String)) {
            throw new IllegalArgumentException("language must be a string.");
        }
        this.language = (String) language;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(Object query) {
        if (query != null && !(query instanceof String)) {
            throw new IllegalArgumentException("query must be a string.");
        }
        this.query = (String) query;
    }

}
