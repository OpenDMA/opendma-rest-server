package org.opendma.rest.server.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public class RepositorySearchRequest extends SearchRequest {

    @JsonProperty("repoId")
    private String repoId;

    public String getRepoId() {
        return repoId;
    }

    public void setRepoId(Object repoId) {
        if (repoId != null && !(repoId instanceof String)) {
            throw new IllegalArgumentException("repoId must be a string.");
        }
        this.repoId = (String) repoId;
    }

}
