package com.ozcaar.invirtual.draft.service;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.dto.configuration.EventConfigurationV2;

@Service
public class EventConfigurationService {

    private static final int MAX_V2_BYTES = 16 * 1024;
    private static final Set<String> TIME_ZONES = ZoneId.getAvailableZoneIds();
    private static final Set<String> ACCENTS = Set.of("burgundy", "olive");
    private static final Pattern MARKUP = Pattern.compile("<[a-zA-Z/!?]");
    private static final JsonMapper V2_MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .withCoercionConfigDefaults(config -> config.setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail))
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();

    public void validate(Integer schemaVersion, JsonNode configuration) {
        if (Integer.valueOf(1).equals(schemaVersion)) {
            requireObject(configuration);
        } else if (Integer.valueOf(2).equals(schemaVersion)) {
            validateV2(configuration);
        } else {
            throw new GlobalBadRequestException("Las versiones de configuración admitidas son 1 y 2.");
        }
    }

    EventConfigurationV2 validateV2(JsonNode configuration) {
        requireObject(configuration);
        EventConfigurationV2 data = readV2(configuration);
        if (data.event() != null) validateEvent(data.event());
        if (data.wedding() != null) validateWedding(data.wedding());
        if (data.appearance() != null && data.appearance().accent() != null
                && !ACCENTS.contains(data.appearance().accent())) {
            throw new GlobalBadRequestException("Los valores admitidos para appearance.accent son burgundy y olive.");
        }
        return data;
    }

    private void requireObject(JsonNode configuration) {
        if (configuration == null || !configuration.isObject()) {
            throw new GlobalBadRequestException("La configuración debe ser un objeto JSON.");
        }
    }

    private EventConfigurationV2 readV2(JsonNode configuration) {
        validateStructure(configuration, 0);
        try {
            if (V2_MAPPER.writeValueAsBytes(configuration).length > MAX_V2_BYTES) {
                throw new GlobalBadRequestException("La configuración v2 supera el límite de 16 KiB.");
            }
            return V2_MAPPER.treeToValue(configuration, EventConfigurationV2.class);
        } catch (JsonProcessingException ex) {
            throw new GlobalBadRequestException("La configuración v2 contiene una propiedad o un tipo de dato no admitido.");
        }
    }

    // Los campos omitidos y los null explícitos serían indistinguibles tras convertir al contrato tipado.
    private void validateStructure(JsonNode node, int depth) {
        if (node.isNull()) {
            throw new GlobalBadRequestException("Omite los campos sin definir en lugar de enviar null en la configuración v2.");
        }
        if (node.isContainerNode() && depth >= 3) {
            throw new GlobalBadRequestException("La estructura de la configuración v2 excede los niveles admitidos.");
        }
        for (JsonNode child : node) {
            validateStructure(child, depth + 1);
        }
    }

    private void validateEvent(EventConfigurationV2.Event event) {
        validateText("event.city", event.city(), 120);
        if (event.venue() != null) {
            validateText("event.venue.name", event.venue().name(), 150);
            validateText("event.venue.address", event.venue().address(), 300);
        }

        if (event.timeZone() != null && !TIME_ZONES.contains(event.timeZone())) {
            throw new GlobalBadRequestException("event.timeZone debe ser una zona horaria IANA válida.");
        }
        if (event.startsAt() == null) return;

        OffsetDateTime startsAt;
        try {
            startsAt = OffsetDateTime.parse(event.startsAt());
        } catch (DateTimeException ex) {
            throw new GlobalBadRequestException("event.startsAt debe incluir fecha, hora y desplazamiento UTC en formato ISO 8601.");
        }
        if (event.timeZone() != null && !ZoneId.of(event.timeZone()).getRules()
                .isValidOffset(startsAt.toLocalDateTime(), startsAt.getOffset())) {
            throw new GlobalBadRequestException("La hora y el desplazamiento de event.startsAt deben ser válidos en event.timeZone.");
        }
    }

    private void validateWedding(EventConfigurationV2.Wedding wedding) {
        validateText("wedding.introduction", wedding.introduction(), 2000);
        if (wedding.couple() == null) return;
        if (wedding.couple().isEmpty() || wedding.couple().size() > 2) {
            throw new GlobalBadRequestException("wedding.couple debe contener uno o dos nombres.");
        }
        for (String name : wedding.couple()) {
            validateText("wedding.couple", name, 100);
        }
    }

    private void validateText(String field, String value, int maxLength) {
        if (value == null) return;
        if (value.isBlank() || value.indexOf('\0') >= 0 || MARKUP.matcher(value).find()
                || value.codePointCount(0, value.length()) > maxLength) {
            throw new GlobalBadRequestException(field + " debe ser texto plano de 1 a " + maxLength + " caracteres.");
        }
    }
}
