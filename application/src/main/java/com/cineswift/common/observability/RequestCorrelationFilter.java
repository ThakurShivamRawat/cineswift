package com.cineswift.common.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * High-precedence servlet filter establishing request correlation.
 *
 * <p>Validates incoming {@code X-Request-ID} against a strict alphanumeric/hyphen/underscore
 * pattern with a max length of 64 characters to eliminate CRLF and log injection. If missing
 * or invalid, a new UUID is generated. The identifier is placed into SLF4J MDC as {@code requestId},
 * written to the HTTP response header, and purged in a {@code finally} block to prevent thread leakage.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelationFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-ID";
    public static final String MDC_REQUEST_ID_KEY = "requestId";

    private static final Pattern VALID_REQUEST_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String incomingId = request.getHeader(REQUEST_ID_HEADER);
        String correlationId;

        if (incomingId != null && VALID_REQUEST_ID_PATTERN.matcher(incomingId).matches()) {
            correlationId = incomingId;
        } else {
            correlationId = UUID.randomUUID().toString();
        }

        MDC.put(MDC_REQUEST_ID_KEY, correlationId);
        response.setHeader(REQUEST_ID_HEADER, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_REQUEST_ID_KEY);
        }
    }
}

