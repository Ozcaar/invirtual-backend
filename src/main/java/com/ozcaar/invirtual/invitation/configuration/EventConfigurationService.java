package com.ozcaar.invirtual.invitation.configuration;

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

@Service
public class EventConfigurationService {

    private static final int MAX_V2_BYTES = 16 * 1024;
    private static final Set<String> TIME_ZONES = ZoneId.getAvailableZoneIds();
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

    public void validateStructure(JsonNode configuration) {
        if (configuration == null || !configuration.isObject()) {
            throw new GlobalBadRequestException("La configuración debe ser un objeto JSON.");
        }
        validateStructure(configuration, 0);
        try {
            if (V2_MAPPER.writeValueAsBytes(configuration).length > MAX_V2_BYTES) {
                throw new GlobalBadRequestException("La configuración v2 supera el límite de 16 KiB.");
            }
        } catch (JsonProcessingException ex) {
            throw new GlobalBadRequestException("No se pudo leer la configuración del evento.");
        }
    }

    public EventConfigurationV2.Event validateCommon(JsonNode configuration) {
        var event = read(configuration, EventConfigurationV2.class).event();
        if (event != null) validateEvent(event);
        return event;
    }

    public <T> T read(JsonNode node, Class<T> contract) {
        try {
            return V2_MAPPER.treeToValue(node, contract);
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

    public static void validateText(String field, String value, int maxLength) {
        if (value == null) return;
        if (value.isBlank() || value.indexOf('\0') >= 0 || MARKUP.matcher(value).find()
                || value.codePointCount(0, value.length()) > maxLength) {
            throw new GlobalBadRequestException(field + " debe ser texto plano de 1 a " + maxLength + " caracteres.");
        }
    }
}
