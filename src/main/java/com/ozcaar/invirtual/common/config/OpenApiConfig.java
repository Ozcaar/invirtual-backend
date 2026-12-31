package com.ozcaar.invirtual.common.config;

import java.util.List;
import java.util.stream.Collectors;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.ozcaar.invirtual.draft.configuration.TemplateConfigurationResolver;
import com.ozcaar.invirtual.draft.dto.create.DraftCreateDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftReadDTO;
import com.ozcaar.invirtual.draft.dto.update.DraftUpdateDTO;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
@Profile("dev")
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        final String securitySchemeName = "bearerAuth";

        return new OpenAPI()
                .info(new Info()
                        .title("InviRtual API")
                        .version("1.0.0")
                        .description("Documentación de la API sistema de invitaciones digitales"))
                .addSecurityItem(new SecurityRequirement().addList(securitySchemeName))
                .components(new Components().addSecuritySchemes(securitySchemeName,
                        new SecurityScheme()
                                .name(securitySchemeName)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }

    // The version and configuration are siblings. A union on configuration alone would admit v1 objects in v2.
    @Bean
    public OpenApiCustomizer draftConfigurationSchemas(List<TemplateConfigurationResolver> resolvers) {
        var contracts = resolvers.stream().collect(Collectors.groupingBy(
                TemplateConfigurationResolver::configurationVersion,
                Collectors.mapping(TemplateConfigurationResolver::configurationType, Collectors.toSet())));
        return api -> {
            var schemas = api.getComponents().getSchemas();
            var converters = ModelConverters.getInstance(api.getOpenapi().startsWith("3.1"));
            contracts.forEach((version, types) -> {
                var configuration = new ComposedSchema();
                for (var type : types) {
                    var model = converters.resolveAsResolvedSchema(new AnnotatedType(type).resolveAsRef(true));
                    model.referencedSchemas.forEach(schemas::putIfAbsent);
                    configuration.addAnyOfItem(model.schema);
                }
                for (var dto : List.of(DraftCreateDTO.class, DraftUpdateDTO.class, DraftReadDTO.class)) {
                    var draft = schemas.get(dto.getSimpleName());
                    if (draft == null) continue;
                    var variant = new ObjectSchema();
                    var versionField = new IntegerSchema();
                    versionField.addEnumItemObject(version);
                    variant.addProperty("schemaVersion", versionField);
                    variant.addProperty("configuration", configuration);
                    if (dto != DraftCreateDTO.class || version != 1) variant.addRequiredItem("schemaVersion");
                    if (dto != DraftCreateDTO.class) variant.addRequiredItem("configuration");
                    draft.addOneOfItem(variant);
                }
            });
        };
    }
}
