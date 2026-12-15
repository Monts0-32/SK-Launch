package com.sk.shared.manifest;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One mod entry inside the {@link ModpackManifest}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModEntry {

    public enum Source { MODRINTH, CURSEFORGE, URL }

    @JsonProperty("name")
    private String name;

    @JsonProperty("slug")
    private String slug;

    @JsonProperty("source")
    private String source = "modrinth";

    @JsonProperty("required")
    private boolean required = true;

    /** Direct download URL override (only used when source == "url"). */
    @JsonProperty("url")
    private String url;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public Source getSourceEnum() {
        if (source == null) return Source.MODRINTH;
        return Source.valueOf(source.toUpperCase());
    }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public boolean isRequired() { return required; }
    public void setRequired(boolean required) { this.required = required; }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
}
