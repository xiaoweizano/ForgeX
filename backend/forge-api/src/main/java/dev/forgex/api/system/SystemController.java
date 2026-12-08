package dev.forgex.api.system;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** System diagnostics endpoints. Health is public in every runtime mode. */
@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "System")
public class SystemController {

    private final SystemStatusService systemStatusService;

    public SystemController(SystemStatusService systemStatusService) {
        this.systemStatusService = systemStatusService;
    }

    @GetMapping("/health")
    @Operation(summary = "Liveness and dependency health")
    public ApiEnvelope<HealthResponse> health(HttpServletRequest request) {
        return ApiEnvelope.ok(systemStatusService.health(), TraceContext.from(request));
    }

    @GetMapping("/info")
    @Operation(summary = "Platform metadata and active catalog versions")
    public ApiEnvelope<SystemInfoResponse> info(HttpServletRequest request) {
        return ApiEnvelope.ok(systemStatusService.info(), TraceContext.from(request));
    }

    @GetMapping("/storage")
    @Operation(summary = "Storage diagnostics without filesystem paths")
    public ApiEnvelope<StorageDiagnosticsResponse> storage(HttpServletRequest request) {
        return ApiEnvelope.ok(systemStatusService.storage(), TraceContext.from(request));
    }
}
