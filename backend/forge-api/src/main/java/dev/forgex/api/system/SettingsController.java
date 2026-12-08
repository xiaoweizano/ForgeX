package dev.forgex.api.system;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.core.platform.SettingsSnapshot;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only safe settings view for the settings page. Updates land with authenticated admin APIs. */
@RestController
@RequestMapping("/api/v1/settings")
@Tag(name = "Settings")
public class SettingsController {

    private final SystemStatusService systemStatusService;
    private final SettingsSnapshot settings;

    public SettingsController(SystemStatusService systemStatusService, SettingsSnapshot settings) {
        this.systemStatusService = systemStatusService;
        this.settings = settings;
    }

    @GetMapping
    @Operation(summary = "Read the safe platform settings view")
    public ApiEnvelope<PlatformSettingsResponse> settings(HttpServletRequest request) {
        return ApiEnvelope.ok(systemStatusService.settings(settings), TraceContext.from(request));
    }
}
