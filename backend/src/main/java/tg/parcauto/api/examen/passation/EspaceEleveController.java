package tg.parcauto.api.examen.passation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.examen.epreuve.MediaExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;

import java.util.List;
import java.util.Map;

/**
 * Espace eleve de Nova Examen, sans compte utilisateur : connexion par le code
 * de l'etablissement, puis jeton de session dans l'en-tete
 * {@value ContexteEleveInterceptor#EN_TETE} ({@link ContexteEleveInterceptor}).
 */
@RestController
@RequestMapping("/api/public/examen")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.EXAMEN, publique = true)
@Tag(name = "Examen - espace eleve")
public class EspaceEleveController {

    private final SessionEleveService sessions;
    private final ExamensEleveService examensEleve;
    private final OuvertureCopieService ouverturesCopie;
    private final PassationService passation;
    private final SynchronisationCopieService synchronisations;
    private final FichierCopieService fichiersCopie;
    private final ResultatCopieService resultats;
    private final HorsLigneService horsLigne;
    private final tg.parcauto.api.examen.structure.StructureService structure;
    private final tg.parcauto.api.examen.bilan.BulletinService bulletins;
    private final tg.parcauto.api.examen.certificat.CertificatService certificats;
    private final tg.parcauto.api.examen.bilan.TableauDeBordExamenService tableau;

    // ------------------------------------------------------------- connexion

    @GetMapping("/etablissements/{code}")
    @Operation(summary = "Verifie le code de l'etablissement et rend son nom")
    public Map<String, Object> etablissement(@PathVariable String code, HttpServletRequest requete) {
        var e = structure.etablissement((Long) requete.getAttribute(ContexteEleveInterceptor.ETABLISSEMENT));
        return Map.of("code", e.getCodePublic(), "nom", e.getNom(), "logo", e.getLogoBase64() != null);
    }

    @GetMapping("/etablissements/{code}/logo")
    @Operation(summary = "Logo de l'etablissement (PNG), affiche dans l'espace eleve")
    public org.springframework.http.ResponseEntity<byte[]> logo(@PathVariable String code, HttpServletRequest requete) {
        return tg.parcauto.api.examen.structure.StructureController.image(
                structure.logo((Long) requete.getAttribute(ContexteEleveInterceptor.ETABLISSEMENT)));
    }

    @PostMapping("/etablissements/{code}/connexion")
    @Operation(summary = "Connexion de l'eleve : matricule et mot de passe")
    public SessionEleveService.Ouverture connecter(@PathVariable String code,
                                                   @Valid @RequestBody SessionEleveService.Connexion c,
                                                   HttpServletRequest requete) {
        return sessions.connecter((Long) requete.getAttribute(ContexteEleveInterceptor.ETABLISSEMENT), c,
                requete.getRemoteAddr(), requete.getHeader("User-Agent"));
    }

    // ------------------------------------------------------------- session

    @GetMapping("/eleve/moi")
    public SessionEleveService.Profil moi(HttpServletRequest requete) {
        return sessions.profil(eleve(requete));
    }

    @PostMapping("/eleve/mot-de-passe")
    public SessionEleveService.Profil changerMotDePasse(@Valid @RequestBody SessionEleveService.ChangementMotDePasse r,
                                                        HttpServletRequest requete) {
        return sessions.changerMotDePasse(eleve(requete), (Long) requete.getAttribute(ContexteEleveInterceptor.SESSION), r);
    }

    @PostMapping("/eleve/deconnexion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deconnecter(HttpServletRequest requete) {
        sessions.deconnecter((Long) requete.getAttribute(ContexteEleveInterceptor.SESSION));
    }

    // ------------------------------------------------------------- examens

    @GetMapping("/eleve/examens")
    @Operation(summary = "Examens de la classe de l'eleve : a venir, disponibles, remis, notes publiees")
    public List<ExamensEleveService.ExamenEleve> examens(HttpServletRequest requete) {
        return examensEleve.mesExamens(eleve(requete));
    }

    @PostMapping("/eleve/examens/{id}/commencer")
    @Operation(summary = "Ouvre la copie (ou la reprend) : questions dans l'ordre tire pour l'eleve, sans les reponses")
    public PassationService.Passation commencer(@PathVariable Long id, @Valid @RequestBody(required = false) OuvertureCopieService.Commencer c,
                                                HttpServletRequest requete) {
        return ouverturesCopie.commencer(eleve(requete), id, c);
    }

    @PostMapping("/eleve/examens/{id}/preparation")
    @Operation(summary = "Telecharge le sujet chiffre pour composer sans internet (ouvert par le code de depart)")
    public HorsLigneService.Paquet preparer(@PathVariable Long id, HttpServletRequest requete) {
        return horsLigne.preparer(eleve(requete), id);
    }

    @GetMapping("/eleve/examens/{id}/preparation/medias/{questionId}")
    @Operation(summary = "Media d'une question du sujet telecharge, chiffre comme le sujet")
    public ResponseEntity<byte[]> mediaPrepare(@PathVariable Long id, @PathVariable Long questionId, HttpServletRequest requete) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("Cache-Control", "no-store").body(horsLigne.media(eleve(requete), id, questionId));
    }

    @PostMapping("/eleve/examens/{id}/demarrage-hors-ligne")
    @Operation(summary = "Annonce une copie commencee sans internet : elle est creee avec l'heure reelle de depart")
    public PassationService.Passation demarrerHorsLigne(@PathVariable Long id, @Valid @RequestBody HorsLigneService.Demarrage d,
                                                        HttpServletRequest requete) {
        return horsLigne.demarrer(eleve(requete), id, d);
    }

    @GetMapping("/eleve/copies/{id}")
    public PassationService.Passation reprendre(@PathVariable Long id, HttpServletRequest requete) {
        return passation.reprendre(eleve(requete), id);
    }

    @PostMapping("/eleve/copies/{id}/synchronisation")
    @Operation(summary = "Envoie les reponses et incidents gardes par l'appareil ; peut remettre la copie")
    public PassationService.Etat synchroniser(@PathVariable Long id, @Valid @RequestBody SynchronisationCopieService.Lot lot,
                                              HttpServletRequest requete) {
        return synchronisations.synchroniser(eleve(requete), id, lot);
    }

    @GetMapping("/eleve/copies/{id}/etat")
    @Operation(summary = "Etat de la copie : statut, sorties, fin prevue (temps ajoute, deblocage)")
    public PassationService.Etat etat(@PathVariable Long id, HttpServletRequest requete) {
        return passation.etat(eleve(requete), id);
    }

    @PostMapping(value = "/eleve/copies/{id}/questions/{questionId}/fichier", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PassationService.Etat deposer(@PathVariable Long id, @PathVariable Long questionId,
                                         @RequestPart("fichier") MultipartFile fichier,
                                         @org.springframework.web.bind.annotation.RequestParam(required = false) java.time.Instant reponduLe,
                                         HttpServletRequest requete) {
        return fichiersCopie.deposerFichier(eleve(requete), id, questionId, fichier, reponduLe);
    }

    @PostMapping(value = "/eleve/copies/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Photo de la camera pendant l'examen (quand l'examen la demande)")
    public void photo(@PathVariable Long id, @RequestPart("photo") MultipartFile photo,
                      @org.springframework.web.bind.annotation.RequestParam(required = false) java.time.Instant priseLe,
                      HttpServletRequest requete) {
        fichiersCopie.deposerPhoto(eleve(requete), id, photo, priseLe);
    }

    @GetMapping("/eleve/copies/{id}/resultat")
    @Operation(summary = "Copie corrigee, une fois les notes publiees")
    public ResultatCopieService.Resultat resultat(@PathVariable Long id, HttpServletRequest requete) {
        return resultats.resultat(eleve(requete), id);
    }

    @GetMapping("/eleve/copies/{id}/questions/{questionId}/media")
    public ResponseEntity<Resource> media(@PathVariable Long id, @PathVariable Long questionId, HttpServletRequest requete) {
        FichierCopieService.Media m = fichiersCopie.media(eleve(requete), id, questionId);
        return MediaExamen.reponse(m.contenu(), m.nom());
    }

    @GetMapping("/eleve/bulletins")
    @Operation(summary = "Periodes de l'annee et presence de notes publiees")
    public List<tg.parcauto.api.examen.bilan.BulletinService.PeriodeEleve> bulletins(HttpServletRequest requete) {
        return bulletins.periodesEleve(eleve(requete));
    }

    @GetMapping("/eleve/bulletins/pdf")
    @Operation(summary = "Bulletin PDF de l'eleve pour une periode (sans periode : l'annee)")
    public ResponseEntity<byte[]> bulletinPdf(@org.springframework.web.bind.annotation.RequestParam(required = false) Long periodeId,
                                              HttpServletRequest requete) {
        Long id = eleve(requete);
        var b = bulletins.bulletinEleve(id, periodeId);
        return tg.parcauto.api.examen.bilan.BilanController.fichierPdf(
                tg.parcauto.api.examen.bilan.PdfExamen.bulletins(b, id), "bulletin-" + b.periode());
    }

    @GetMapping("/eleve/tableau-de-bord")
    @Operation(summary = "Tableau de bord de l'eleve : ses examens, ses notes, ses moyennes face a la classe")
    public tg.parcauto.api.examen.bilan.TableauDeBordExamenService.TableauEleve tableauDeBord(HttpServletRequest requete) {
        return tableau.eleve(eleve(requete));
    }

    @GetMapping("/eleve/copies/{id}/pdf")
    @Operation(summary = "Copie corrigee en PDF, une fois l'examen termine et les notes visibles")
    public ResponseEntity<byte[]> copiePdf(@PathVariable Long id, HttpServletRequest requete) {
        return tg.parcauto.api.examen.bilan.BilanController.fichierPdf(resultats.copiePdf(eleve(requete), id), "copie-" + id);
    }

    @GetMapping("/eleve/copies/{id}/certificat")
    @Operation(summary = "Certificat de reussite de la copie (PDF)")
    public ResponseEntity<byte[]> certificat(@PathVariable Long id, HttpServletRequest requete) {
        return tg.parcauto.api.examen.bilan.BilanController.fichierPdf(certificats.pdfEleve(eleve(requete), id),
                "certificat-" + id);
    }

    private static Long eleve(HttpServletRequest requete) {
        Object id = requete.getAttribute(ContexteEleveInterceptor.ELEVE);
        if (id == null) {
            throw new ContexteEleveInterceptor.SessionEleveExpireeException();
        }
        return (Long) id;
    }
}
