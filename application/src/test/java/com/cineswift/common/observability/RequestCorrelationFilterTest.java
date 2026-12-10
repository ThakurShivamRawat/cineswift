package com.cineswift.common.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RequestCorrelationFilterTest {

    @Autowired
    private MockMvc mockMvc;

    private final RequestCorrelationFilter filter = new RequestCorrelationFilter();

    @Test
    @DisplayName("Filter uses valid incoming X-Request-ID, populates MDC during execution, and clears MDC after completion")
    void validIncomingRequestId() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestCorrelationFilter.REQUEST_ID_HEADER, "client-req-12345_ABC");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> mdcValueDuringExecution = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            mdcValueDuringExecution.set(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY));
        };

        filter.doFilter(request, response, chain);

        assertThat(mdcValueDuringExecution.get()).isEqualTo("client-req-12345_ABC");
        assertThat(response.getHeader(RequestCorrelationFilter.REQUEST_ID_HEADER)).isEqualTo("client-req-12345_ABC");
        assertThat(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY)).isNull();
    }

    @Test
    @DisplayName("Filter generates new UUID when X-Request-ID header is missing or blank")
    void missingOrBlankRequestIdGeneratesUuid() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> mdcValueDuringExecution = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            mdcValueDuringExecution.set(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY));
        };

        filter.doFilter(request, response, chain);

        assertThat(mdcValueDuringExecution.get()).isNotNull();
        assertThat(response.getHeader(RequestCorrelationFilter.REQUEST_ID_HEADER))
                .isNotNull()
                .isEqualTo(mdcValueDuringExecution.get());
        assertThat(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY)).isNull();
    }

    @Test
    @DisplayName("Filter rejects invalid X-Request-ID (CRLF injection or special chars) and generates a safe UUID")
    void invalidRequestIdReplacedWithGeneratedUuid() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestCorrelationFilter.REQUEST_ID_HEADER, "injected\r\nHeader: Attack");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> mdcValueDuringExecution = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            mdcValueDuringExecution.set(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY));
        };

        filter.doFilter(request, response, chain);

        assertThat(mdcValueDuringExecution.get())
                .isNotNull()
                .isNotEqualTo("injected\r\nHeader: Attack")
                .matches("^[a-zA-Z0-9_-]{1,64}$");
        assertThat(response.getHeader(RequestCorrelationFilter.REQUEST_ID_HEADER))
                .isEqualTo(mdcValueDuringExecution.get());
        assertThat(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY)).isNull();
    }

    @Test
    @DisplayName("Filter cleans up MDC even when downstream filter chain throws exception")
    void cleansUpMdcOnException() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain chain = (req, res) -> {
            assertThat(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY)).isNotNull();
            throw new RuntimeException("Simulated downstream filter failure");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Simulated downstream filter failure");

        assertThat(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY)).isNull();
    }

    @Test
    @DisplayName("Filter rejects excessively long X-Request-ID (>64 chars) and generates a safe UUID")
    void excessivelyLongRequestIdReplacedWithGeneratedUuid() throws ServletException, IOException {
        String longId = "a".repeat(65);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestCorrelationFilter.REQUEST_ID_HEADER, longId);
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> mdcValueDuringExecution = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            mdcValueDuringExecution.set(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY));
        };

        filter.doFilter(request, response, chain);

        assertThat(mdcValueDuringExecution.get())
                .isNotNull()
                .isNotEqualTo(longId)
                .matches("^[a-zA-Z0-9_-]{1,64}$");
        assertThat(response.getHeader(RequestCorrelationFilter.REQUEST_ID_HEADER))
                .isEqualTo(mdcValueDuringExecution.get());
        assertThat(MDC.get(RequestCorrelationFilter.MDC_REQUEST_ID_KEY)).isNull();
    }

    @Test
    @DisplayName("MockMvc: Incoming X-Request-ID is reflected in HTTP response headers")
    void mockMvcReflectsRequestIdHeader() throws Exception {
        mockMvc.perform(get("/actuator/health")
                        .header("X-Request-ID", "trace-id-abc-987"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-ID", "trace-id-abc-987"));
    }

    @Test
    @DisplayName("MockMvc: Unauthenticated request still receives X-Request-ID header and returns 401")
    void mockMvcSecurityNeutralityMaintainsRequestId() throws Exception {
        mockMvc.perform(get("/actuator/metrics")
                        .header("X-Request-ID", "unauth-trace-123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-ID", "unauth-trace-123"));
    }
}

