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
        Map<String, String> champs = new LinkedHashMap<>();
        for (FieldError f : ex.getBindingResult().getFieldErrors()) {
            champs.putIfAbsent(f.getField(), probleme(f));
        }
        ex.getBindingResult().getGlobalErrors().forEach(g ->
                champs.putIfAbsent(g.getObjectName(), g.getDefaultMessage() == null ? "valeur non valide" : g.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, aCorriger(champs), req, champs);
    }

    /** Contrainte posee sur un parametre de methode (@Validated) : meme message que pour un formulaire. */
    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleContraintes(jakarta.validation.ConstraintViolationException ex,
                                                                HttpServletRequest req) {
        Map<String, String> champs = new LinkedHashMap<>();
        for (jakarta.validation.ConstraintViolation<?> v : ex.getConstraintViolations()) {
            String chemin = v.getPropertyPath().toString();
            // arg0.lignes[1].quantite : le nom de la methode et de l'argument ne disent rien a l'utilisateur.
            String champ = chemin.contains(".") ? chemin.substring(chemin.indexOf('.') + 1) : chemin;
            int point = champ.indexOf('.');
            if (point > 0 && !champ.substring(0, point).contains("[")) {
                champ = champ.substring(point + 1);
            }
            champs.putIfAbsent(champ, MessagesErreur.probleme(v));
        }
        return build(HttpStatus.BAD_REQUEST, aCorriger(champs), req, champs);
    }

    /** Contrainte sur un parametre d'URL (@RequestParam @Min...). */
    @ExceptionHandler(org.springframework.web.method.annotation.HandlerMethodValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidationMethode(
            org.springframework.web.method.annotation.HandlerMethodValidationException ex, HttpServletRequest req) {
        Map<String, String> champs = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(r -> {
            String nom = r.getMethodParameter().getParameterName();
            r.getResolvableErrors().forEach(e -> champs.putIfAbsent(nom == null ? "parametre" : nom,
                    e.getDefaultMessage() == null ? "valeur non valide" : e.getDefaultMessage()));
        });
        return build(HttpStatus.BAD_REQUEST, aCorriger(champs), req, champs);
    }

    /** Ce qui ne va pas dans un champ, en francais, d'apres la contrainte d'origine quand on l'a. */
    private static String probleme(FieldError f) {
        try {
            return MessagesErreur.probleme(f.unwrap(jakarta.validation.ConstraintViolation.class));
        } catch (IllegalArgumentException pasUneContrainte) {
            // Erreur de conversion du formulaire (texte a la place d'un nombre...).
            return f.isBindingFailure() ? "valeur non valide"
                    : f.getDefaultMessage() == null ? "valeur non valide" : f.getDefaultMessage();
        }
    }

    /** « Vérifiez ces champs : Nom : obligatoire ; Prix de vente : ne peut pas être négatif. » */
    private static String aCorriger(Map<String, String> champs) {
        if (champs.isEmpty()) {
            return "Certaines valeurs ne sont pas acceptées : vérifiez le formulaire.";
        }
        String liste = champs.entrySet().stream()
                .map(e -> MessagesErreur.libelleChamp(e.getKey()) + " : " + e.getValue())
                .collect(Collectors.joining(" ; "));
        return (champs.size() == 1 ? "Vérifiez ce champ : " : "Vérifiez ces champs : ") + liste + ".";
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
        return build(HttpStatus.CONFLICT, ContraintesBase.message(ex), req, null);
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

    /** Valeur illisible dans un formulaire (texte a la place d'un nombre, date mal ecrite...) : le champ est nomme. */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleCorpsIllisible(
            org.springframework.http.converter.HttpMessageNotReadableException ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, MessagesErreur.valeurIllisible(ex.getCause()), req, null);
    }

    /** Parametre d'adresse ou de filtre mal forme (texte a la place d'un nombre, par exemple). */
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleParametreIllisible(
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, MessagesErreur.libelleChamp(ex.getName()) + " : "
                + MessagesErreur.attendu(ex.getRequiredType()) + ".", req, null);
    }

    @ExceptionHandler(org.springframework.web.bind.MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleParametreManquant(
            org.springframework.web.bind.MissingServletRequestParameterException ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, MessagesErreur.libelleChamp(ex.getParameterName())
                + " : obligatoire, à renseigner.", req, null);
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
        return build(HttpStatus.FORBIDDEN,
                "Action non autorisée pour votre profil : demandez à un administrateur de vous en donner le droit.", req, null);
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

    /** Espace eleve de Nova Examen et espace parent de l'Ecole : session absente ou expiree, retour a la connexion. */
    @ExceptionHandler({tg.parcauto.api.examen.passation.ContexteEleveInterceptor.SessionEleveExpireeException.class,
            tg.parcauto.api.ecole.ContexteParentInterceptor.SessionParentExpireeException.class})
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
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur inattendue du serveur : réessayez. Si elle se répète, "
                + "signalez-la à l'assistance avec l'heure (" + java.time.LocalTime.now(java.time.ZoneOffset.UTC)
                .withNano(0) + " UTC) et l'écran utilisé.", req, null);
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
