package com.cineswift.movie.internal.cloudinary;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "cineswift.poster.cloudinary")
@Getter
@Setter
public class CloudinaryProperties {
    private boolean enabled = false;
    private String cloudName;
    private String apiKey;
    private String apiSecret;
}
