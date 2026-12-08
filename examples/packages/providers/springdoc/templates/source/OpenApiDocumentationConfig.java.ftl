package ${project.packageName}.docs;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Central OpenAPI metadata. Controller annotations (@Tag, @Operation, @ApiResponse) enrich the
 * generated specification; keep the document honest as the API evolves.
 */
@Configuration
public class OpenApiDocumentationConfig {

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("${project.name?xml} API")
                        .version("${project.version?xml}")
<#if project.description??>
                        .description("${project.description?xml}")
</#if>
                        );
    }
}
