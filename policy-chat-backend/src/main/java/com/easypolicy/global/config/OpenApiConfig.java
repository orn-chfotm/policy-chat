package com.easypolicy.global.config;

import com.easypolicy.global.response.FailResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    /** 모든 API에 공통인 500 응답을 붙인다. */
    @Bean
    public OpenApiCustomizer internalErrorCustomizer() {
        return openApi -> {
            ModelConverters.getInstance().read(FailResponse.class)
                    .forEach((name, schema) -> openApi.getComponents().addSchemas(name, schema));
            Content content = new Content().addMediaType("application/json",
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/FailResponse")));
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation ->
                    operation.getResponses().addApiResponse("500",
                            new ApiResponse().description("`INTERNAL_ERROR`: 서버 오류").content(content))));
        };
    }
}
