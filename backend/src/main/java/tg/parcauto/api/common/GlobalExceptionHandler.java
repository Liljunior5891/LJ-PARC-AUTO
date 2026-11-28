package tg.parcauto.api.common;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(ResourceNotFoundException ex, HttpServletRequest req) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), req, null);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Map<String, Object>> handleBusiness(BusinessException ex, HttpServletRequest req) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), req, null);
    }

    @ExceptionHandler(LimiteurRequetes.TropDeRequetesException.class)
    public ResponseEntity<Map<String, Object>> handleTropDeRequetes(LimiteurRequetes.TropDeRequetesException ex,
                                                                    HttpServletRequest req) {
        return build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), req, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex,
                                                               HttpServletRequest req) {
        Map<String, String> champs = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(FieldError::getField,
                        f -> f.getDefaultMessage() == null ? "valeur invalide" : f.getDefaultMessage(),
                        (a, b) -> a));
        return build(HttpStatus.BAD_REQUEST, "Donnees invalides", req, champs);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleIntegrity(DataIntegrityViolationException ex,
                                                              HttpServletRequest req) {
        // Deux comptes crees en meme temps avec la meme adresse (majuscules comprises).
        if (String.valueOf(ex.getMostSpecificCause().getMessage()).contains("ux_utilisateur_email_minuscules")) {
            return build(HttpStatus.CONFLICT, "Cette adresse est deja utilisee par un compte", req, null);
        }
        String cause = String.valueOf(ex.getMostSpecificCause().getMessage());
        if (cause.contains("ux_abo_paiement_attente")) {
            return build(HttpStatus.CONFLICT, "Un paiement attend deja la validation", req, null);
        }
        if (cause.contains("ux_abo_paiement_reference")) {
            return build(HttpStatus.CONFLICT, "Cette reference de paiement a deja ete declaree", req, null);
        }
        return build(HttpStatus.CONFLICT, "Violation de contrainte d'integrite (doublon ou reference manquante)",
                req, null);
    }

    /** Tri sur une propriete inconnue : erreur de la requete, pas du serveur. */
    @ExceptionHandler({org.springframework.data.mapping.PropertyReferenceException.class,
            org.springframework.dao.InvalidDataAccessApiUsageException.class})
    public ResponseEntity<Map<String, Object>> handleTriInconnu(RuntimeException ex, HttpServletRequest req) {
        boolean tri = ex instanceof org.springframework.data.mapping.PropertyReferenceException
                || ex.getCause() instanceof org.springframework.data.mapping.PropertyReferenceException;
        if (!tri) {
            return handleTechnique(ex, req);
        }
        return build(HttpStatus.BAD_REQUEST, "Critere de tri inconnu", req, null);
    }

    /** Identifiant ou parametre mal forme (texte a la place d'un nombre, par exemple). */
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, Object>> handleRequeteMalFormee(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, "Requete mal formee", req, null);
    }

    /** Deux modifications simultanees du meme enregistrement : la seconde est refusee proprement. */
    @ExceptionHandler({org.springframework.orm.ObjectOptimisticLockingFailureException.class,
            jakarta.persistence.OptimisticLockException.class})
    public ResponseEntity<Map<String, Object>> handleConflitVersion(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.CONFLICT,
                "Cet enregistrement vient d'etre modifie par ailleurs : rechargez la page puis recommencez", req, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex, HttpServletRequest req) {
        return build(HttpStatus.FORBIDDEN, "Acces refuse", req, null);
    }

    @ExceptionHandler(tg.parcauto.api.plateforme.module.ModuleNonActiveException.class)
    public ResponseEntity<Map<String, Object>> handleModuleNonActive(
            tg.parcauto.api.plateforme.module.ModuleNonActiveException ex, HttpServletRequest req) {
        return build(HttpStatus.FORBIDDEN, ex.getMessage(), req, null);
    }

    /** Module en maintenance : 503, avec l'heure de retour prevue pour la page de maintenance. */
    @ExceptionHandler(tg.parcauto.api.plateforme.maintenance.MaintenanceEnCoursException.class)
    public ResponseEntity<Map<String, Object>> handleMaintenance(
            tg.parcauto.api.plateforme.maintenance.MaintenanceEnCoursException ex, HttpServletRequest req) {
        ResponseEntity<Map<String, Object>> reponse = build(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), req, null);
        Map<String, Object> corps = reponse.getBody();
        corps.put("code", "MAINTENANCE");
        corps.put("module", ex.getModule().name());
        corps.put("moduleLibelle", ex.getModule().getLibelle());
        corps.put("finPrevue", ex.getFinPrevue());
        long secondes = Math.max(60, java.time.Duration.between(Instant.now(), ex.getFinPrevue()).getSeconds());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(org.springframework.http.HttpHeaders.RETRY_AFTER, String.valueOf(secondes)).body(corps);
    }

    @ExceptionHandler(tg.parcauto.api.plateforme.abonnement.AbonnementExpireException.class)
    public ResponseEntity<Map<String, Object>> handleAbonnementExpire(
            tg.parcauto.api.plateforme.abonnement.AbonnementExpireException ex, HttpServletRequest req) {
        return build(HttpStatus.PAYMENT_REQUIRED, ex.getMessage(), req, null);
    }

    /** Espace eleve de Nova Examen : session absente ou expiree, retour a la connexion. */
    @ExceptionHandler(tg.parcauto.api.examen.passation.ContexteEleveInterceptor.SessionEleveExpireeException.class)
    public ResponseEntity<Map<String, Object>> handleSessionEleve(RuntimeException ex, HttpServletRequest req) {
        return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), req, null);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, Object>> handleAuth(AuthenticationException ex, HttpServletRequest req) {
        return build(HttpStatus.UNAUTHORIZED, "Identifiants invalides", req, null);
    }

    /**
     * Une URL inconnue est une erreur du client, pas une panne : sans ce cas
     * particulier, le filet de securite ci-dessous la presenterait en 500.
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleCheminInconnu(
            org.springframework.web.servlet.resource.NoResourceFoundException ex,
            HttpServletRequest req) {
        return build(HttpStatus.NOT_FOUND, "Ressource introuvable : " + req.getRequestURI(), req, null);
    }

    /**
     * Filet de securite : sans lui, une erreur technique survenue dans un controleur
     * remonte la chaine de filtres et se presente au client en 403, ce qui masque la cause.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleTechnique(Exception ex, HttpServletRequest req) {
        log.error("Erreur technique sur {} : {}", req.getRequestURI(), ex.getMessage(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique du serveur", req, null);
    }

    private ResponseEntity<Map<String, Object>> build(HttpStatus status, String message,
                                                      HttpServletRequest req, Map<String, String> champs) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", req.getRequestURI());
        if (champs != null) {
            body.put("champs", champs);
        }
        return ResponseEntity.status(status).body(body);
    }
}
