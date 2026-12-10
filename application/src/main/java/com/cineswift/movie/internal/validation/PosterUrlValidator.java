package com.cineswift.movie.internal.validation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class PosterUrlValidator {

    private final Set<String> allowedHosts;
    private final String cloudinaryCloudName;

    public PosterUrlValidator(
            @Value("${cineswift.poster.allowed-hosts:}") String allowedHostsConfig,
            @Value("${cineswift.poster.cloudinary.cloud-name:}") String cloudinaryCloudName) {
        if (allowedHostsConfig != null && !allowedHostsConfig.isBlank()) {
            this.allowedHosts = Arrays.stream(allowedHostsConfig.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(s -> s.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet());
        } else {
            this.allowedHosts = Collections.emptySet();
        }
        this.cloudinaryCloudName = cloudinaryCloudName != null ? cloudinaryCloudName.trim() : null;
    }

    public void validatePosterUrls(Collection<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return;
        }

        boolean hasAllowedHosts = !allowedHosts.isEmpty();
        boolean hasCloudinary = cloudinaryCloudName != null && !cloudinaryCloudName.isEmpty();

        if (!hasAllowedHosts && !hasCloudinary) {
            throw new IllegalStateException("Poster storage is not configured (neither cineswift.poster.allowed-hosts nor cineswift.poster.cloudinary.cloud-name is set); cannot validate poster URLs");
        }

        for (String rawUrl : urls) {
            if (rawUrl == null || rawUrl.trim().isEmpty()) {
                throw new IllegalArgumentException("Poster URL cannot be blank");
            }

            URI uri;
            try {
                uri = URI.create(rawUrl.trim());
            } catch (Exception ex) {
                throw new IllegalArgumentException("Malformed poster URL: " + rawUrl, ex);
            }

            if (uri.getScheme() == null || !"https".equalsIgnoreCase(uri.getScheme())) {
                throw new IllegalArgumentException("Poster URL must use HTTPS scheme: " + rawUrl);
            }

            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw new IllegalArgumentException("Poster URL host is missing: " + rawUrl);
            }

            String lowerHost = host.toLowerCase(Locale.ROOT);
            String path = uri.getPath();

            if (lowerHost.equals("res.cloudinary.com") || lowerHost.contains("cloudinary.com")) {
                if (!hasCloudinary) {
                    throw new IllegalArgumentException("Cloudinary poster URL rejected: Cloudinary cloud name is not configured");
                }
                if (path == null || path.isBlank() || path.equals("/")) {
                    throw new IllegalArgumentException("Invalid Cloudinary path in poster URL: " + rawUrl);
                }
                String[] segments = path.split("/+");
                // segments[0] is empty if path starts with "/", so segments[1] is the cloud name
                int cloudIndex = (segments.length > 1 && segments[0].isEmpty()) ? 1 : 0;
                if (segments.length <= cloudIndex || !segments[cloudIndex].equalsIgnoreCase(cloudinaryCloudName)) {
                    throw new IllegalArgumentException(String.format(
                            "Cloudinary poster URL account '%s' does not match configured cloud name '%s': %s",
                            segments.length > cloudIndex ? segments[cloudIndex] : "unknown",
                            cloudinaryCloudName,
                            rawUrl));
                }
                if (!path.contains("/image/upload/") && !path.contains("/image/")) {
                    throw new IllegalArgumentException("Invalid Cloudinary asset delivery path in poster URL: " + rawUrl);
                }
            } else {
                if (!allowedHosts.contains(lowerHost)) {
                    throw new IllegalArgumentException("Poster URL host '" + host + "' is not approved in cineswift.poster.allowed-hosts");
                }
                if (path == null || path.trim().isEmpty() || path.trim().equals("/")) {
                    throw new IllegalArgumentException("Poster URL path cannot be empty: " + rawUrl);
                }
            }
        }
    }
}

