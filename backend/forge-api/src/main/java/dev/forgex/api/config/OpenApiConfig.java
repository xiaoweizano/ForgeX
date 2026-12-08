package dev.forgex.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata for the Springdoc UI. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI forgexOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("ForgeX API")
                        .version("0.1.0-draft")
                        .description("Platform diagnostics and generation APIs. All responses use the"
                                + " {code, message, data, traceId} envelope."));
    }
}
