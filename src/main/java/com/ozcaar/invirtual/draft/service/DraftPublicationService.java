package com.ozcaar.invirtual.draft.service;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.auth.service.AuthService;
import com.ozcaar.invirtual.billing.repository.CheckoutAttemptRepository;
import com.ozcaar.invirtual.common.model.manytomany.UserInvitationModel;
import com.ozcaar.invirtual.common.repository.UserInvitationRepository;
import com.ozcaar.invirtual.draft.dto.create.DraftPublishDTO;
import com.ozcaar.invirtual.draft.dto.create.DraftPublishDTO.Mode;
import com.ozcaar.invirtual.draft.dto.read.DraftPublishReadDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftPublishReadDTO.Capabilities;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.model.DraftModel;
import com.ozcaar.invirtual.draft.repository.DraftRepository;
import com.ozcaar.invirtual.entitlement.model.EntitlementModel;
import com.ozcaar.invirtual.entitlement.repository.EntitlementRepository;
import com.ozcaar.invirtual.entitlement.service.EntitlementService;
import com.ozcaar.invirtual.invitation.model.InvitationModel;
import com.ozcaar.invirtual.invitation.policy.DemoInvitationPolicy;
import com.ozcaar.invirtual.invitation.policy.EntitlementInvitationPolicy;
import com.ozcaar.invirtual.invitation.repository.InvitationRepository;
import com.ozcaar.invirtual.invitation.service.InvitationService;
import com.ozcaar.invirtual.template.model.TemplateModel;
import com.ozcaar.invirtual.user.model.UserModel;
import com.ozcaar.invirtual.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DraftPublicationService {

    private final AuthService authService;
    private final UserRepository userRepository;
    private final DraftRepository draftRepository;
    private final CheckoutAttemptRepository checkoutAttemptRepository;
    private final InvitationRepository invitationRepository;
    private final UserInvitationRepository userInvitationRepository;
    private final EntitlementRepository entitlementRepository;
    private final EntitlementService entitlementService;

    @Value("${app.draft-publication.enabled:false}")
    private boolean enabled;

    @Transactional
    public DraftPublishReadDTO publish(DraftPublishDTO request) {
        if (!enabled) {
            throw new DraftPublicationException(HttpStatus.SERVICE_UNAVAILABLE, "PUBLICATION_DISABLED",
                    "La publicación de borradores todavía no está habilitada.");
        }
        UserModel authenticatedUser = authService.getUserFromToken()
                .orElseThrow(() -> new DraftPublicationException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Usuario no registrado."));
        // Lock order: user, draft, entitlement. A user row exists even when no entitlement does.
        UserModel user = userRepository.findForPublication(authenticatedUser.getUserId())
                .orElseThrow(() -> new DraftPublicationException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Usuario no registrado."));

        Optional<InvitationModel> previous = invitationRepository.findPublication(user.getUserId(), request.draftId());
        if (previous.isPresent()) {
            InvitationModel invitation = previous.get();
            Mode originalMode = Boolean.TRUE.equals(invitation.getIsDemo()) ? Mode.DEMO : Mode.ENTITLEMENT;
            if (!Objects.equals(invitation.getSourceDraftVersion(), request.version()) || originalMode != request.mode()) {
                throw conflict("PUBLICATION_REQUEST_MISMATCH", "Este borrador ya fue publicado con otra versión o modalidad.");
            }
            return toDto(invitation, true);
        }

        DraftModel draft = draftRepository.findByIdAndUser_UserId(request.draftId(), user.getUserId())
                .orElseThrow(() -> new DraftPublicationException(HttpStatus.NOT_FOUND, "DRAFT_NOT_FOUND", "Borrador no encontrado."));
        if (!Objects.equals(draft.getId(), request.draftId()) || !Objects.equals(draft.getVersion(), request.version())) {
            throw conflict("DRAFT_CHANGED", "El borrador cambió. Recupéralo antes de publicar.");
        }
        if (checkoutAttemptRepository.findPendingByUserId(user.getUserId()).isPresent()) {
            throw conflict("CHECKOUT_IN_PROGRESS", "Resuelve el Checkout pendiente antes de publicar el borrador.");
        }
        validateForPublication(draft, user);

        EntitlementModel entitlement = null;
        if (request.mode() == Mode.DEMO) {
            if (!draft.getPlan().isActive()) throw invalid("PLAN_INACTIVE", "No se puede publicar una demo sobre un plan inactivo.");
        } else {
            entitlement = entitlementRepository.findAvailableForUpdate(user.getSupabaseId(), Pageable.unpaged())
                    .stream().findFirst().orElse(null);
            if (entitlement == null) {
                if (!draft.getPlan().isActive()) throw invalid("PLAN_INACTIVE", "El plan ya no admite nuevas compras.");
                throw conflict("PAYMENT_REQUIRED", "Necesitas adquirir un derecho para publicar este evento. No se inició ningún pago.");
            }
            validateEntitlement(entitlement, draft);
        }

        LocalDateTime now = LocalDateTime.now();
        if (request.mode() == Mode.DEMO
                && userInvitationRepository.existsActiveDemoInvitation(user.getSupabaseId(), now)) {
            throw conflict("DEMO_NOT_ELIGIBLE", "Ya tienes otra demostración activa y vigente.");
        }

        return toDto(persistPublication(draft, user, entitlement, now), false);
    }

    InvitationModel persistPublication(DraftModel draft, UserModel user, EntitlementModel entitlement, LocalDateTime now) {
        InvitationModel invitation = new InvitationModel();
        invitation.setName(draft.getName().trim());
        invitation.setSlugUrl(InvitationService.toSlug(draft.getSlugUrl()));
        invitation.setInvitationTypeId(draft.getInvitationType());
        invitation.setSourceDraftUuid(draft.getId());
        invitation.setSourceDraftVersion(draft.getVersion());
        invitation.setSelectedPlan(draft.getPlan());
        invitation.setTemplate(draft.getTemplate());
        invitation.setTemplateSnapshot(templateSnapshot(draft.getTemplate()));
        invitation.setConfiguration(draft.getConfiguration().deepCopy());
        invitation.setSchemaVersion(draft.getSchemaVersion());
        invitation.setCreationDate(now);
        invitation.setActive(true);
        if (entitlement == null) {
            new DemoInvitationPolicy(now).apply(invitation);
        } else {
            new EntitlementInvitationPolicy(entitlement, now).apply(invitation);
        }
        ObjectNode capabilities = JsonNodeFactory.instance.objectNode();
        capabilities.put("maxPeople", invitation.getMaxPeople());
        capabilities.put("durationDays", entitlement == null ? DemoInvitationPolicy.DURATION_DAYS : entitlement.getDurationDays());
        invitation.setCapabilitiesSnapshot(capabilities);

        // Persist the invitation before linking or consuming its entitlement.
        invitationRepository.saveAndFlush(invitation);
        UserInvitationModel ownership = new UserInvitationModel();
        ownership.setUser(user);
        ownership.setInvitation(invitation);
        ownership.setCreated_at(now);
        userInvitationRepository.save(ownership);
        if (entitlement != null) entitlementService.consume(entitlement, invitation, now);
        draftRepository.delete(draft);
        draftRepository.flush();
        return invitation;
    }

    void validateForPublication(DraftModel draft, UserModel user) {
        if (draft.getPlan() == null) throw invalid("PLAN_REQUIRED", "Selecciona un plan.");
        if (draft.getInvitationType() == null) throw invalid("TYPE_REQUIRED", "Selecciona un tipo de evento.");
        if (!draft.getInvitationType().isActive()) throw invalid("TYPE_INACTIVE", "El tipo de evento está desactivado.");
        if (draft.getName() == null || draft.getName().trim().length() < 3 || draft.getName().trim().length() > 100) {
            throw invalid("INVALID_NAME", "El nombre debe tener entre 3 y 100 caracteres.");
        }
        String slug = InvitationService.toSlug(draft.getSlugUrl());
        if (slug.length() < 3 || slug.length() > 50) throw invalid("INVALID_SLUG", "El identificador del enlace debe tener entre 3 y 50 caracteres.");
        // Publication v1 accepts only empty personalizations; JSON never grants plan features.
        JsonNode configuration = draft.getConfiguration();
        if (!Integer.valueOf(1).equals(draft.getSchemaVersion()) || configuration == null
                || !configuration.isObject() || configuration.size() != 0) {
            throw invalid("INVALID_CONFIGURATION", "La publicación v1 solo admite schemaVersion: 1 y configuration: {}. Conserva el borrador para corregirlo.");
        }
        TemplateModel template = draft.getTemplate();
        if (template == null) throw invalid("TEMPLATE_REQUIRED", "Selecciona una plantilla antes de publicar.");
        // Inactive revisions already selected by the draft remain valid.
        boolean planMatches = template.getPlans().stream().anyMatch(plan -> plan.getId().equals(draft.getPlan().getId()));
        boolean typeMatches = template.getInvitationTypes().stream()
                .anyMatch(type -> type.getInvitationTypeId().equals(draft.getInvitationType().getInvitationTypeId()));
        if (!planMatches || !typeMatches) throw invalid("TEMPLATE_INCOMPATIBLE", "La plantilla no es compatible con el plan o tipo del borrador.");
        JsonNode initial = template.getInitialConfiguration();
        if (template.getSchemaVersion() != 1 || initial == null || !initial.isObject()) {
            throw invalid("TEMPLATE_SCHEMA_UNSUPPORTED", "La definición de plantilla no tiene un formato de publicación v1 válido.");
        }
        if (userInvitationRepository.findByUserSupabaseIdAndInvitationName(user.getSupabaseId(), draft.getName().trim()).isPresent()) {
            throw conflict("NAME_IN_USE", "Ya tienes una invitación con ese nombre.");
        }
        if (userInvitationRepository.existsByUserSupabaseIdAndInvitationSlugUrl(user.getSupabaseId(), slug)) {
            throw conflict("SLUG_IN_USE", "El identificador del enlace ya está en uso.");
        }
    }

    void validateEntitlement(EntitlementModel entitlement, DraftModel draft) {
        if (entitlement.getPlan() == null) throw conflict("ENTITLEMENT_PLAN_UNKNOWN", "El derecho no tiene un plan recuperable. No se ha consumido.");
        if (!entitlement.getPlan().getId().equals(draft.getPlan().getId())) {
            throw conflict("ENTITLEMENT_PLAN_MISMATCH", "El derecho disponible corresponde a otro plan.");
        }
        if (entitlement.getConsumedAt() != null || entitlement.getInvitation() != null
                || entitlement.getMaxPeople() == null || entitlement.getMaxPeople() <= 0
                || entitlement.getDurationDays() == null || entitlement.getDurationDays() <= 0) {
            throw conflict("ENTITLEMENT_INVALID", "El derecho no está disponible o sus capacidades no son válidas.");
        }
    }

    private ObjectNode templateSnapshot(TemplateModel template) {
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        snapshot.put("id", template.getId().toString());
        snapshot.put("code", template.getCode());
        snapshot.put("revision", template.getRevision());
        snapshot.put("name", template.getName());
        snapshot.put("schemaVersion", template.getSchemaVersion());
        // Archive visual defaults separately: they do not authorize any functionality.
        snapshot.set("initialConfiguration", template.getInitialConfiguration());
        return snapshot;
    }

    private DraftPublishReadDTO toDto(InvitationModel invitation, boolean replayed) {
        JsonNode capabilities = invitation.getCapabilitiesSnapshot();
        return new DraftPublishReadDTO(invitation.getInvitationUuid(), invitation.getSourceDraftUuid(),
                invitation.getSourceDraftVersion(), Boolean.TRUE.equals(invitation.getIsDemo()) ? Mode.DEMO : Mode.ENTITLEMENT,
                replayed, invitation.getTemplate().getId(), invitation.getCreationDate(), invitation.getLimitDate(),
                new Capabilities(capabilities.path("maxPeople").asInt(), capabilities.path("durationDays").asInt()));
    }

    private DraftPublicationException invalid(String reason, String message) {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, reason, message);
    }

    private DraftPublicationException conflict(String reason, String message) {
        return new DraftPublicationException(HttpStatus.CONFLICT, reason, message);
    }
}
