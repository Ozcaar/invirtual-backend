package com.ozcaar.invirtual.draft.controller;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.ozcaar.invirtual.common.exception.documentation.DraftCheckoutApiDoc;
import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.draft.dto.create.DraftCheckoutCreateDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftCheckoutReadDTO;
import com.ozcaar.invirtual.draft.service.DraftCheckoutService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/draft/checkout")
@RequiredArgsConstructor
@Tag(name = "Checkout de borradores", description = "Sesiones de Stripe Checkout vinculadas al borrador del usuario.")
public class DraftCheckoutController implements DraftCheckoutApiDoc {

    private final DraftCheckoutService checkoutService;

    @Override
    @PostMapping
    public ResponseEntity<DraftCheckoutReadDTO> start(@Valid @RequestBody DraftCheckoutCreateDTO dto) {
        var result = checkoutService.start(dto);
        var response = result.created()
                ? ResponseEntity.created(URI.create("/api/draft/checkout/" + result.checkout().attemptId()))
                : ResponseEntity.ok();
        return response.cacheControl(CacheControl.noStore()).body(result.checkout());
    }

    @Override
    @GetMapping("/{attemptId}")
    public ResponseEntity<DraftCheckoutReadDTO> get(@PathVariable("attemptId") UUID attemptId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.get(attemptId));
    }

    @Override
    @GetMapping("/current")
    public ResponseEntity<DraftCheckoutReadDTO> getCurrent() {
        return checkoutService.getCurrent()
                .map(checkout -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkout))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    @Override
    @PostMapping("/{attemptId}/cancel")
    public ResponseEntity<DraftCheckoutReadDTO> cancel(@PathVariable("attemptId") UUID attemptId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.cancel(attemptId));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> invalidAttemptId() {
        return ResponseEntity.badRequest()
                .body(new ApiError(400, "BAD_REQUEST", "El identificador del intento debe ser un UUID válido."));
    }
}
