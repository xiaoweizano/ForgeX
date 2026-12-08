package dev.forgex.api.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.common.id.UlidIdGenerator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter(new UlidIdGenerator()))
                .build();
    }

    @Test
    void validationFailureUsesEnvelopeAndSafeFieldErrors() throws Exception {
        String response = mockMvc.perform(post("/api/v1/_test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Trace-Id", "client-trace-123")
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Trace-Id", "client-trace-123"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.data.violations[0].field").value("name"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode json = objectMapper.readTree(response);
        assertThat(json.get("traceId").asText()).isEqualTo("client-trace-123");
        assertThat(response).doesNotContain("Exception").doesNotContain("stack");
    }

    @Test
    void malformedBodyIsRejectedWithoutInternalDetails() throws Exception {
        mockMvc.perform(post("/api/v1/_test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.Code").doesNotExist())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("The request body is missing or malformed."));
    }

    @Test
    void unsupportedMethodIsMapped() throws Exception {
        mockMvc.perform(get("/api/v1/_test/validate"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void invalidTraceIdIsReplaced() throws Exception {
        String response = mockMvc.perform(post("/api/v1/_test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Trace-Id", "bad trace id")
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String traceId = objectMapper.readTree(response).get("traceId").asText();
        assertThat(traceId).matches("^[0-9A-HJKMNP-TV-Z]{26}$");
    }

    @RestController
    @RequestMapping("/api/v1/_test")
    static class TestController {

        @PostMapping("/validate")
        void validate(@Valid @RequestBody TestRequest request) {
            // Intentionally empty: validation must happen before the method body.
        }
    }

    record TestRequest(@NotBlank String name) {}
}
