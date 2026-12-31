package com.ozcaar.invirtual.draft.configuration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.configuration.TemplateConfigurationResolver.TemplateKey;
import com.ozcaar.invirtual.template.model.TemplateModel;

@Component
public class TemplateConfigurationRegistry {

    private final Map<TemplateKey, TemplateConfigurationResolver> resolvers;

    public TemplateConfigurationRegistry(List<TemplateConfigurationResolver> resolvers) {
        this.resolvers = resolvers.stream().collect(Collectors.toUnmodifiableMap(
                TemplateConfigurationResolver::key, Function.identity()));
    }

    public Optional<TemplateConfigurationResolver> find(TemplateModel template) {
        var key = new TemplateKey(template.getCode(), template.getRevision(), template.getSchemaVersion());
        return Optional.ofNullable(resolvers.get(key));
    }

    public void validateDraft(TemplateModel template, Integer version, JsonNode configuration) {
        if (template != null) {
            var resolver = find(template).orElseThrow(() ->
                    new GlobalBadRequestException("La revisión de plantilla seleccionada no está admitida."));
            if (!Integer.valueOf(resolver.configurationVersion()).equals(version)) {
                throw new GlobalBadRequestException("La versión de configuración no es compatible con la revisión seleccionada.");
            }
            resolver.validatePartial(configuration);
            return;
        }

        // Validate the entire object against one contract, without selecting a design or applying defaults.
        var candidates = resolvers.values().stream()
                .filter(resolver -> Integer.valueOf(resolver.configurationVersion()).equals(version))
                .toList();
        if (candidates.isEmpty()) {
            throw new GlobalBadRequestException("La versión de configuración no está admitida.");
        }
        for (var candidate : candidates) {
            try {
                candidate.validatePartial(configuration);
                return;
            } catch (GlobalBadRequestException ex) {
                if (candidates.size() == 1) throw ex;
            }
        }
        throw new GlobalBadRequestException("La configuración no coincide con ningún contrato admitido para esta versión.");
    }
}
