package com.cineswift.movie.internal.validation;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class YouTubeTrailerValidator {

    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{11}$");

    private static final Pattern WATCH_URL_PATTERN =
            Pattern.compile("^(?:https?:)?//(?:www\\.|m\\.)?youtube\\.com/watch\\?(?:.*&)?v=([a-zA-Z0-9_-]{11})(?:&.*)?$", Pattern.CASE_INSENSITIVE);

    private static final Pattern SHORT_URL_PATTERN =
            Pattern.compile("^(?:https?:)?//(?:www\\.)?youtu\\.be/([a-zA-Z0-9_-]{11})(?:\\?.*)?$", Pattern.CASE_INSENSITIVE);

    private static final Pattern SHORTS_URL_PATTERN =
            Pattern.compile("^(?:https?:)?//(?:www\\.|m\\.)?youtube\\.com/shorts/([a-zA-Z0-9_-]{11})(?:\\?.*)?$", Pattern.CASE_INSENSITIVE);

    private static final Pattern EMBED_URL_PATTERN =
            Pattern.compile("^(?:https?:)?//(?:www\\.|m\\.)?youtube\\.com/embed/([a-zA-Z0-9_-]{11})(?:\\?.*)?$", Pattern.CASE_INSENSITIVE);

    /**
     * Extracts the 11-character YouTube video ID from a URL.
     * Throws IllegalArgumentException if the URL is blank, malformed, not HTTPS, or not an accepted YouTube format.
     */
    public String extractVideoId(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("YouTube trailer URL cannot be blank");
        }

        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Malformed YouTube trailer URL: " + trimmed, ex);
        }

        if (uri.getScheme() == null || !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("YouTube trailer URL must use HTTPS scheme: " + trimmed);
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("YouTube trailer URL host is missing: " + trimmed);
        }

        String lowerHost = host.toLowerCase(Locale.ROOT);
        if (!lowerHost.equals("youtube.com") && !lowerHost.endsWith(".youtube.com") && !lowerHost.equals("youtu.be") && !lowerHost.endsWith(".youtu.be")) {
            throw new IllegalArgumentException("YouTube trailer URL host '" + host + "' is not a supported YouTube domain");
        }

        Matcher matcher = WATCH_URL_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            return validateExtractedId(matcher.group(1), trimmed);
        }

        matcher = SHORT_URL_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            return validateExtractedId(matcher.group(1), trimmed);
        }

        matcher = SHORTS_URL_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            return validateExtractedId(matcher.group(1), trimmed);
        }

        matcher = EMBED_URL_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            return validateExtractedId(matcher.group(1), trimmed);
        }

        throw new IllegalArgumentException("Unsupported YouTube trailer URL format: " + trimmed);
    }

    private String validateExtractedId(String videoId, String rawUrl) {
        if (videoId == null || !VIDEO_ID_PATTERN.matcher(videoId).matches()) {
            throw new IllegalArgumentException("Extracted video ID '" + videoId + "' is invalid for URL: " + rawUrl);
        }
        return videoId;
    }

    /**
     * Normalizes and deduplicates a collection of YouTube trailer URLs.
     * Returns canonical watch URLs deduplicated by underlying video ID.
     */
    public Set<String> normalizeAndDeduplicate(Collection<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return Set.of();
        }

        Set<String> seenVideoIds = new LinkedHashSet<>();
        Set<String> normalizedUrls = new LinkedHashSet<>();

        for (String url : urls) {
            String videoId = extractVideoId(url);
            if (seenVideoIds.add(videoId)) {
                normalizedUrls.add("https://www.youtube.com/watch?v=" + videoId);
            }
        }

        return normalizedUrls;
    }
}

