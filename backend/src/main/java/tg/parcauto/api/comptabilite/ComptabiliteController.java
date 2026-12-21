package tg.parcauto.api.comptabilite;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.pointdevente.rapport.ExportRapport;
import tg.parcauto.api.pointdevente.rapport.Rapport;
import tg.parcauto.api.pointdevente.rapport.Rapport.Format;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Comptabilite : administrateur et comptable ; reglages et reouverture d'un mois a l'administrateur. */
@RestController
@RequestMapping("/api/compta")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.COMPTABILITE)
@PreAuthorize("hasAnyRole('ADMIN','COMPTABLE')")
@Tag(name = "Comptabilite")
public class ComptabiliteController {

    private static final MediaType EXCEL = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ComptabiliteService compta;
    private final SocieteService societe;

    @GetMapping("/reglages")
    public ComptabiliteService.Reglages reglages() {
        return compta.reglages();
    }

    @PutMapping("/reglages")
    @PreAuthorize("hasRole('ADMIN')")
    public ComptabiliteService.Reglages modifierReglages(@Valid @RequestBody ComptabiliteService.Reglages r) {
        return compta.modifierReglages(r);
    }

    @GetMapping("/comptes")
    public List<ComptabiliteService.CompteReponse> plan() {
        return compta.plan();
    }

    @PostMapping("/comptes")
    @ResponseStatus(HttpStatus.CREATED)
    public ComptabiliteService.CompteReponse creerCompte(@Valid @RequestBody ComptabiliteService.CompteRequete r) {
        return compta.creerCompte(r);
    }

    @PutMapping("/comptes/{id}")
    public ComptabiliteService.CompteReponse modifierCompte(@PathVariable Long id, @Valid @RequestBody ComptabiliteService.CompteRequete r) {
        return compta.modifierCompte(id, r);
    }

    @GetMapping("/affectations")
    @Operation(summary = "Compte de charge de chaque categorie de depense")
    public List<ComptabiliteService.Affectation> affectations() {
        return compta.affectations();
    }

    @PutMapping("/affectations")
    public void affecter(@Valid @RequestBody ComptabiliteService.AffectationRequete r) {
        compta.affecter(r);
    }

    @GetMapping("/ecritures")
    public List<ComptabiliteService.EcritureReponse> ecritures(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                               @RequestParam(required = false) String journal,
                                                               @RequestParam(required = false) String q) {
        return compta.ecritures(du, borne(du, au), journal, q);
    }

    @PostMapping("/ecritures")
    @ResponseStatus(HttpStatus.CREATED)
    public ComptabiliteService.EcritureReponse saisir(@Valid @RequestBody ComptabiliteService.EcritureRequete r,
                                                      @AuthenticationPrincipal UtilisateurPrincipal p) {
        return compta.saisir(r, p.getNomComplet());
    }

    public record Extourne(LocalDate date) {
    }

    @PostMapping("/ecritures/{id}/extourner")
    @Operation(summary = "Contre-passe une ecriture saisie a la main")
    public ComptabiliteService.EcritureReponse extourner(@PathVariable Long id, @RequestBody(required = false) Extourne r,
                                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        return compta.extourner(id, r == null ? null : r.date(), p.getNomComplet());
    }

    @GetMapping("/grand-livre")
    public List<ComptabiliteService.CompteDuLivre> grandLivre(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                              @RequestParam(required = false) String compte) {
        return compta.grandLivre(du, borne(du, au), compte);
    }

    @GetMapping("/balance")
    public List<ComptabiliteService.LigneBalance> balance(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return compta.balance(du, borne(du, au));
    }

    @GetMapping("/resultat")
    public List<EtatsFinanciers.Ligne> resultat(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return compta.compteDeResultat(du, borne(du, au));
    }

    @GetMapping("/bilan")
    public EtatsFinanciers.Bilan bilan(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return compta.bilan(au);
    }

    @GetMapping("/tva")
    public ComptabiliteService.Tva tva(@RequestParam String mois) {
        return compta.tva(mois(mois));
    }

    @GetMapping("/mois")
    public List<ComptabiliteService.Mois> lesMois() {
        return compta.mois();
    }

    @PostMapping("/mois/{mois}/cloture")
    public void cloturer(@PathVariable String mois) {
        compta.cloturer(mois(mois));
    }

    @DeleteMapping("/mois/{mois}/cloture")
    @PreAuthorize("hasRole('ADMIN')")
    public void rouvrir(@PathVariable String mois) {
        compta.rouvrir(mois(mois));
    }

    @GetMapping("/rapprochement")
    public List<ComptabiliteService.MouvementRapprochement> rapprochement(
            @RequestParam String compte,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return compta.rapprochement(compte, du, borne(du, au));
    }

    @GetMapping("/rapprochement/solde")
    public ComptabiliteService.SoldeCompte solde(@RequestParam String compte,
                                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        if (!compte.matches("5[0-9]{1,11}")) {
            throw new BusinessException("Choisissez un compte de tresorerie (classe 5)");
        }
        return compta.soldeCompte(compte, au);
    }

    public record Nombre(int nombre) {
    }

    @PostMapping("/rapprochement")
    public Nombre pointer(@Valid @RequestBody ComptabiliteService.Pointage p) {
        return new Nombre(compta.pointer(p));
    }

    public record Periode(LocalDate du, LocalDate au) {
    }

    @PostMapping("/rattraper")
    @Operation(summary = "Repasse les operations des modules sur la periode : cree les ecritures qui manquent")
    public Nombre rattraper(@RequestBody Periode p) {
        if (p == null || p.du() == null || p.au() == null) {
            throw new BusinessException("Indiquez la periode");
        }
        return new Nombre(compta.rattraper(p.du(), p.au()));
    }

    // ------------------------------------------------------------- exports

    @GetMapping("/export/{etat}")
    @Operation(summary = "Journal, grand livre, balance, compte de resultat, bilan ou TVA en Excel (xlsx) ou PDF")
    public ResponseEntity<byte[]> exporter(@PathVariable String etat,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                           @RequestParam(required = false) String journal,
                                           @RequestParam(required = false) String compte,
                                           @RequestParam(required = false) String mois,
                                           @RequestParam(defaultValue = "xlsx") String format) {
        LocalDate fin = au == null ? LocalDate.now(SourcesComptables.FUSEAU) : au;
        LocalDate debut = du == null ? fin.withDayOfYear(1) : du;
        String periode = "Du " + JOUR.format(debut) + " au " + JOUR.format(fin);
        Rapport r = switch (etat) {
            case "journal" -> {
                Rapport.Constructeur c = new Rapport.Constructeur("JOURNAL", "Journal" + (journal == null ? "" : " " + journal), periode)
                        .colonne("date", "Date", Format.DATE).colonne("numero", "Ecriture", Format.TEXTE)
                        .colonne("journal", "Jnl", Format.TEXTE).colonne("piece", "Piece", Format.TEXTE)
                        .colonne("compte", "Compte", Format.TEXTE).colonne("libelle", "Libelle", Format.TEXTE)
                        .colonne("debit", "Debit", Format.MONTANT).colonne("credit", "Credit", Format.MONTANT);
                java.math.BigDecimal td = java.math.BigDecimal.ZERO;
                for (ComptabiliteService.EcritureReponse e : compta.ecritures(debut, borne(debut, fin), journal, null)) {
                    for (ComptabiliteService.LigneReponse l : e.lignes()) {
                        c.ligne(e.date(), e.numero(), e.journal(), e.piece(), l.compte(),
                                l.libelle() != null ? e.libelle() + " - " + l.libelle() : e.libelle(), l.debit(), l.credit());
                        td = td.add(l.debit());
                    }
                }
                yield c.total("debit", td).total("credit", td).construire();
            }
            case "grand-livre" -> {
                Rapport.Constructeur c = new Rapport.Constructeur("GRAND_LIVRE", "Grand livre", periode)
                        .colonne("compte", "Compte", Format.TEXTE).colonne("date", "Date", Format.DATE)
                        .colonne("numero", "Ecriture", Format.TEXTE).colonne("libelle", "Libelle", Format.TEXTE)
                        .colonne("debit", "Debit", Format.MONTANT).colonne("credit", "Credit", Format.MONTANT)
                        .colonne("solde", "Solde", Format.MONTANT);
                for (ComptabiliteService.CompteDuLivre g : compta.grandLivre(debut, borne(debut, fin), compte)) {
                    String nom = g.compte() + (g.libelle() == null ? "" : " " + g.libelle());
                    c.ligne(nom, null, null, "Solde au " + JOUR.format(debut), null, null, g.ouverture());
                    for (ComptabiliteService.MouvementCompte m : g.mouvements()) {
                        c.ligne(nom, m.date(), m.numero(), m.libelle(), m.debit(), m.credit(), m.solde());
                    }
                    c.ligne(nom, null, null, "Total du compte", g.debit(), g.credit(), g.cloture());
                }
                yield c.construire();
            }
            case "balance" -> {
                Rapport.Constructeur c = new Rapport.Constructeur("BALANCE", "Balance generale", periode)
                        .colonne("compte", "Compte", Format.TEXTE).colonne("libelle", "Libelle", Format.TEXTE)
                        .colonne("od", "Ouverture debit", Format.MONTANT).colonne("oc", "Ouverture credit", Format.MONTANT)
                        .colonne("md", "Mouvements debit", Format.MONTANT).colonne("mc", "Mouvements credit", Format.MONTANT)
                        .colonne("sd", "Solde debiteur", Format.MONTANT).colonne("sc", "Solde crediteur", Format.MONTANT);
                java.math.BigDecimal[] t = new java.math.BigDecimal[6];
                java.util.Arrays.fill(t, java.math.BigDecimal.ZERO);
                for (ComptabiliteService.LigneBalance b : compta.balance(debut, borne(debut, fin))) {
                    c.ligne(b.compte(), b.libelle(), b.ouvertureDebit(), b.ouvertureCredit(), b.mouvementDebit(), b.mouvementCredit(),
                            b.soldeDebit(), b.soldeCredit());
                    java.math.BigDecimal[] v = {b.ouvertureDebit(), b.ouvertureCredit(), b.mouvementDebit(), b.mouvementCredit(),
                            b.soldeDebit(), b.soldeCredit()};
                    for (int i = 0; i < 6; i++) {
                        t[i] = t[i].add(v[i]);
                    }
                }
                String[] cles = {"od", "oc", "md", "mc", "sd", "sc"};
                for (int i = 0; i < 6; i++) {
                    c.total(cles[i], t[i]);
                }
                yield c.construire();
            }
            case "resultat" -> {
                Rapport.Constructeur c = new Rapport.Constructeur("RESULTAT", "Compte de resultat", periode)
                        .colonne("code", "Ref", Format.TEXTE).colonne("libelle", "Rubrique", Format.TEXTE)
                        .colonne("montant", "Montant", Format.MONTANT);
                for (EtatsFinanciers.Ligne l : compta.compteDeResultat(debut, borne(debut, fin))) {
                    c.ligne(l.code(), l.total() ? l.libelle().toUpperCase() : l.libelle(), l.montant());
                }
                yield c.construire();
            }
            case "bilan" -> {
                EtatsFinanciers.Bilan b = compta.bilan(fin);
                Rapport.Constructeur c = new Rapport.Constructeur("BILAN", "Bilan", "Au " + JOUR.format(fin))
                        .colonne("cote", "", Format.TEXTE).colonne("code", "Ref", Format.TEXTE)
                        .colonne("libelle", "Rubrique", Format.TEXTE).colonne("montant", "Montant net", Format.MONTANT);
                b.actif().forEach(l -> c.ligne("Actif", l.code(), l.libelle(), l.montant()));
                c.ligne("Actif", "BZ", "TOTAL ACTIF", b.totalActif());
                b.passif().forEach(l -> c.ligne("Passif", l.code(), l.libelle(), l.montant()));
                c.ligne("Passif", "DZ", "TOTAL PASSIF", b.totalPassif());
                yield c.construire();
            }
            case "tva" -> {
                ComptabiliteService.Tva t = compta.tva(mois(mois == null ? YearMonth.from(fin).toString() : mois));
                Rapport.Constructeur c = new Rapport.Constructeur("TVA", "Declaration de TVA", "Mois " + t.mois())
                        .colonne("nature", "Nature", Format.TEXTE).colonne("date", "Date", Format.DATE)
                        .colonne("numero", "Ecriture", Format.TEXTE).colonne("libelle", "Libelle", Format.TEXTE)
                        .colonne("montant", "TVA", Format.MONTANT);
                t.collectees().forEach(l -> c.ligne("Collectee", l.date(), l.numero(), l.libelle(), l.montant()));
                t.deductibles().forEach(l -> c.ligne("Deductible", l.date(), l.numero(), l.libelle(), l.montant()));
                c.indicateur("TVA collectee", t.collectee(), Format.MONTANT).indicateur("TVA deductible", t.deductible(), Format.MONTANT)
                        .indicateur("TVA a payer", t.aPayer(), Format.MONTANT).indicateur("Credit de TVA", t.credit(), Format.MONTANT);
                yield c.construire();
            }
            default -> throw new BusinessException("Etat inconnu");
        };
        boolean pdf = "pdf".equalsIgnoreCase(format);
        byte[] contenu = pdf ? ExportRapport.pdf(r, SourcesComptables.FUSEAU, societe.entite().getNom())
                : ExportRapport.excel(r, SourcesComptables.FUSEAU);
        String nom = "compta-" + etat + "-" + (etat.equals("bilan") ? fin : debut + "-" + fin) + (pdf ? ".pdf" : ".xlsx");
        return ResponseEntity.ok()
                .contentType(pdf ? MediaType.APPLICATION_PDF : EXCEL)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nom).build().toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(contenu);
    }

    private static LocalDate borne(LocalDate du, LocalDate au) {
        if (au.isBefore(du)) {
            throw new BusinessException("La fin de la periode precede son debut");
        }
        if (du.plusYears(5).isBefore(au)) {
            throw new BusinessException("Periode de cinq ans au plus");
        }
        return au;
    }

    private static YearMonth mois(String mois) {
        try {
            return YearMonth.parse(mois);
        } catch (RuntimeException e) {
            throw new BusinessException("Mois attendu au format AAAA-MM");
        }
    }
}
