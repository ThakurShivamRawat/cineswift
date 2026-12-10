package com.cineswift.movie.internal.service;

import com.cineswift.movie.api.exception.YouTubeServiceUnavailableException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
public class YouTubeTrailerServiceImpl implements YouTubeTrailerService {

    private final String apiKey;
    private final String apiUrl;
    private final RestClient restClient;

    @Autowired
    public YouTubeTrailerServiceImpl(
            @Value("${cineswift.youtube.api-key:}") String apiKey,
            @Value("${cineswift.youtube.api-url:https://www.googleapis.com/youtube/v3}") String apiUrl,
            Optional<RestClient.Builder> restClientBuilder) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.apiUrl = apiUrl != null && !apiUrl.isBlank() ? apiUrl.trim() : "https://www.googleapis.com/youtube/v3";
        this.restClient = restClientBuilder != null && restClientBuilder.isPresent()
                ? restClientBuilder.get().baseUrl(this.apiUrl).build()
                : RestClient.builder().baseUrl(this.apiUrl).build();
    }

    public YouTubeTrailerServiceImpl(String apiKey, String apiUrl, RestClient restClient) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.apiUrl = apiUrl != null && !apiUrl.isBlank() ? apiUrl.trim() : "https://www.googleapis.com/youtube/v3";
        this.restClient = restClient;
    }

    @Override
    public void validateTrailersAvailable(Collection<String> videoIds) {
        if (videoIds == null || videoIds.isEmpty()) {
            return;
        }

        if (apiKey.isBlank()) {
            throw new YouTubeServiceUnavailableException("YouTube API key is not configured in cineswift.youtube.api-key; cannot validate trailer availability");
        }

        Set<String> distinctIds = new LinkedHashSet<>(videoIds);
        List<String> idList = new ArrayList<>(distinctIds);

        for (int i = 0; i < idList.size(); i += 50) {
            List<String> chunk = idList.subList(i, Math.min(i + 50, idList.size()));
            String idsParam = String.join(",", chunk);

            YouTubeVideoListResponse response;
            try {
                response = restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/videos")
                                .queryParam("part", "id,status")
                                .queryParam("id", idsParam)
                                .queryParam("key", apiKey)
                                .build())
                        .retrieve()
                        .body(YouTubeVideoListResponse.class);
            } catch (Exception ex) {
                log.warn("YouTube Data API call failed during trailer validation: {}", ex.getMessage());
                throw new YouTubeServiceUnavailableException("YouTube service is currently unavailable for trailer validation: " + ex.getMessage(), ex);
            }

            if (response == null || response.items() == null) {
                log.warn("YouTube Data API returned empty or null body during trailer validation");
                throw new YouTubeServiceUnavailableException("YouTube service returned an invalid response during trailer validation");
            }

            Map<String, YouTubeVideoStatus> statusMap = response.items().stream()
                    .filter(item -> item.id() != null)
                    .collect(Collectors.toMap(YouTubeVideoItem::id, YouTubeVideoItem::status, (a, b) -> a));

            for (String vidId : chunk) {
                YouTubeVideoStatus status = statusMap.get(vidId);
                if (status == null) {
                    throw new IllegalArgumentException("YouTube video " + vidId + " is unavailable or does not exist");
                }
                if (status.privacyStatus() != null && "private".equalsIgnoreCase(status.privacyStatus())) {
                    throw new IllegalArgumentException("YouTube video " + vidId + " is private and cannot be used as a trailer");
                }
                if (status.uploadStatus() != null && ("rejected".equalsIgnoreCase(status.uploadStatus()) || "failed".equalsIgnoreCase(status.uploadStatus()))) {
                    throw new IllegalArgumentException("YouTube video " + vidId + " upload status is " + status.uploadStatus());
                }
            }
        }
    }

    @Override
    public Set<String> findConfirmedUnavailableVideoIds(Collection<String> videoIds) {
        if (videoIds == null || videoIds.isEmpty()) {
            return Set.of();
        }

        if (apiKey.isBlank()) {
            log.warn("YouTube API key is not configured; skipping periodic trailer pruning");
            return Set.of();
        }

        Set<String> distinctIds = new LinkedHashSet<>(videoIds);
        List<String> idList = new ArrayList<>(distinctIds);
        Set<String> unavailable = new HashSet<>();

        for (int i = 0; i < idList.size(); i += 50) {
            List<String> chunk = idList.subList(i, Math.min(i + 50, idList.size()));
            String idsParam = String.join(",", chunk);

            try {
                YouTubeVideoListResponse response = restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/videos")
                                .queryParam("part", "id,status")
                                .queryParam("id", idsParam)
                                .queryParam("key", apiKey)
                                .build())
                        .retrieve()
                        .body(YouTubeVideoListResponse.class);

                if (response != null && response.items() != null) {
                    Map<String, YouTubeVideoStatus> statusMap = response.items().stream()
                            .filter(item -> item.id() != null)
                            .collect(Collectors.toMap(YouTubeVideoItem::id, YouTubeVideoItem::status, (a, b) -> a));

                    for (String vidId : chunk) {
                        YouTubeVideoStatus status = statusMap.get(vidId);
                        if (status == null) {
                            unavailable.add(vidId);
                        } else if (status.privacyStatus() != null && "private".equalsIgnoreCase(status.privacyStatus())) {
                            unavailable.add(vidId);
                        } else if (status.uploadStatus() != null && ("rejected".equalsIgnoreCase(status.uploadStatus()) || "failed".equalsIgnoreCase(status.uploadStatus()))) {
                            unavailable.add(vidId);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Transient YouTube Data API failure during periodic trailer check for chunk: {}. Stored trailers preserved.", ex.getMessage());
                // Inconclusive/transient failure: do not treat chunk as unavailable
            }
        }

        return unavailable;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record YouTubeVideoListResponse(
            String kind,
            List<YouTubeVideoItem> items
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record YouTubeVideoItem(
            String id,
            YouTubeVideoStatus status
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record YouTubeVideoStatus(
            String uploadStatus,
            String privacyStatus,
            Boolean embeddable
    ) {}
}
