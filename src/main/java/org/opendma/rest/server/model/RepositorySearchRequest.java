package org.opendma.rest.server.model;

import javax.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonProperty;

public class RepositorySearchRequest extends SearchRequest {

    @NotNull
    @JsonProperty("repoId")
    private String repoId;

    public String getRepoId() {
        return repoId;
    }

    public void setRepoId(String repoId) {
        this.repoId = repoId;
    }

}
