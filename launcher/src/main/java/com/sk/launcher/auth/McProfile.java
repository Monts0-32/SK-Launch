package com.sk.launcher.auth;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/** Cached login result: MC profile + tokens. Stored in {@code ~/.sk-launch/token.json}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class McProfile {

    @JsonProperty("uuid")
    public String uuid;

    @JsonProperty("username")
    public String username;

    @JsonProperty("mcAccessToken")
    public String mcAccessToken;

    @JsonProperty("msRefreshToken")
    public String msRefreshToken;

    @JsonProperty("savedAt")
    public String savedAt = Instant.now().toString();
}
