package com.ozcaar.invirtual.draft.configuration;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.ozcaar.invirtual.invitation.configuration.EventConfigurationV2;
import com.ozcaar.invirtual.invitation.configuration.EventContentValidator;
import com.ozcaar.invirtual.template.configuration.TemplateConfigurationResolver;
import com.ozcaar.invirtual.draft.dto.create.DraftCreateDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftReadDTO;
import com.ozcaar.invirtual.draft.dto.update.DraftUpdateDTO;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;

@Configuration
@Profile("dev")
public class DraftOpenApiConfig {

    @Bean
    public OpenApiCustomizer draftConfigurationSchemas(List<EventContentValidator> contents,
            List<TemplateConfigurationResolver> visuals) {
        return api -> {
            var schemas = api.getComponents().getSchemas();
            var converters = ModelConverters.getInstance(api.getOpenapi().startsWith("3.1"));
            Map<String, Class<?>> owners = new HashMap<>();
            var common = properties(EventConfigurationV2.class, converters, schemas, owners);
            var contentBlocks = new LinkedHashMap<String, Map<String, Schema>>();
            var visualBlocks = new LinkedHashMap<String, Map<String, Schema>>();
            contents.forEach(content -> {
                var key = content.contract();
                contentBlocks.put(key.code() + ":" + key.version(),
                        properties(content.contentType(), converters, schemas, owners));
            });
            visuals.forEach(visual -> {
                var key = visual.contract();
                visualBlocks.put(key.code() + ":" + key.version(),
                        properties(visual.visualType(), converters, schemas, owners));
            });

            // Partial objects overlap at {}. Only the sibling version variants are mutually exclusive.
            var partial = new ComposedSchema();
            var creation = new ComposedSchema();
            partial.setDescription("El tipo determina el contenido y la plantilla determina las preferencias visuales. "
                    + "Consulta los contratos del catálogo. El servidor verifica la compatibilidad de los identificadores.");
            contentBlocks.put("", Map.of());
            visualBlocks.put("", Map.of());
            contentBlocks.forEach((content, fields) -> visualBlocks.forEach((visual, preferences) -> {
                var shape = new ObjectSchema();
                shape.setAdditionalProperties(false);
                common.forEach(shape::addProperty);
                fields.forEach(shape::addProperty);
                preferences.forEach(shape::addProperty);
                if (!content.isEmpty()) shape.addExtension("x-content-contract", content);
                if (!visual.isEmpty()) shape.addExtension("x-visual-contract", visual);
                partial.addAnyOfItem(shape);

                // Creation has no previous blocks to preserve. Require a reference for each supplied domain.
                var selection = new ObjectSchema();
                selection.addProperty("configuration", shape);
                if (!content.isEmpty()) {
                    selection.addRequiredItem("invitationTypeId");
                    selection.addProperty("invitationTypeId", new IntegerSchema());
                }
                if (!visual.isEmpty()) {
                    selection.addRequiredItem("templateId");
                    selection.addProperty("templateId", new io.swagger.v3.oas.models.media.StringSchema().format("uuid"));
                }
                creation.addAnyOfItem(selection);
            }));

            for (var dto : List.of(DraftCreateDTO.class, DraftUpdateDTO.class, DraftReadDTO.class)) {
                var draft = schemas.get(dto.getSimpleName());
                if (draft == null) continue;
                for (int version : List.of(1, 2)) {
                    var variant = new ObjectSchema();
                    var versionField = new IntegerSchema();
                    versionField.addEnumItemObject(version);
                    variant.addProperty("schemaVersion", versionField);
                    if (version == 2 && dto == DraftCreateDTO.class) {
                        variant.addAllOfItem(creation);
                    } else {
                        variant.addProperty("configuration", version == 1 ? new ObjectSchema() : partial);
                    }
                    if (dto != DraftCreateDTO.class || version != 1) variant.addRequiredItem("schemaVersion");
                    if (dto != DraftCreateDTO.class) variant.addRequiredItem("configuration");
                    draft.addOneOfItem(variant);
                }
            }
        };
    }

    @SuppressWarnings("rawtypes")
    private Map<String, Schema> properties(Class<?> type, ModelConverters converters,
            Map<String, Schema> schemas, Map<String, Class<?>> owners) {
        var model = converters.resolveAsResolvedSchema(new AnnotatedType(type).resolveAsRef(false));
        model.referencedSchemas.forEach((name, schema) -> {
            var previous = owners.putIfAbsent(name, type);
            if ((previous != null && previous != type) || (previous == null && schemas.containsKey(name)
                    && !schemas.get(name).equals(schema))) {
                throw new IllegalStateException("Nombre de esquema OpenAPI duplicado: " + name);
            }
            schemas.put(name, schema);
        });
        return model.schema.getProperties();
    }
}
