package tg.parcauto.api.pointdevente.restauration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tg.parcauto.api.pointdevente.catalogue.PostePreparation;
import tg.parcauto.api.pointdevente.vente.ModePaiementPdv;
import tg.parcauto.api.pointdevente.vente.VenteDto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

public final class RestaurationDto {

    private RestaurationDto() {
    }

    // ------------------------------------------------------------ salles

    public record SalleRequete(
            @NotBlank @Size(max = 80) String nom,
            Integer ordre,
            Boolean actif) {
    }

    public record SalleReponse(Long id, String nom, int ordre, boolean actif) {

        public static SalleReponse de(Salle s) {
            return new SalleReponse(s.getId(), s.getNom(), s.getOrdre(), s.isActif());
        }
    }

    public record TableRequete(
            @NotNull Long salleId,
            @NotBlank @Size(max = 40) String nom,
            @Min(1) @Max(100) Integer places,
            TableRestaurant.Forme forme,
            @Min(0) @Max(TableRestaurant.LARGEUR_PLAN) Integer posX,
            @Min(0) @Max(TableRestaurant.HAUTEUR_PLAN) Integer posY,
            @Min(4) @Max(40) Integer largeur,
            @Min(4) @Max(40) Integer hauteur,
            Boolean actif) {
    }

    public record TableReponse(
            Long id, Long salleId, String nom, int places, TableRestaurant.Forme forme,
            int posX, int posY, int largeur, int hauteur, boolean actif, String jetonQr) {

        public static TableReponse de(TableRestaurant t) {
            return new TableReponse(t.getId(), t.getSalle().getId(), t.getNom(), t.getPlaces(), t.getForme(),
                    t.getPosX(), t.getPosY(), t.getLargeur(), t.getHauteur(), t.isActif(),
                    // Le jeton du QR (commande sans compte) n'est montre qu'au gerant et a l'administrateur.
                    tg.parcauto.api.pointdevente.catalogue.CatalogueDto.gestionnaire() ? t.getJetonQr() : null);
        }
    }

    /** Deplacement d'une table sur le plan, enregistre en lot apres l'edition. */
    public record PositionTable(
            @NotNull Long id,
            @NotNull @Min(0) @Max(TableRestaurant.LARGEUR_PLAN) Integer posX,
            @NotNull @Min(0) @Max(TableRestaurant.HAUTEUR_PLAN) Integer posY) {
    }

    /** Une table du plan et la commande qui l'occupe, s'il y en a une. */
    public record TablePlan(TableReponse table, CommandeResume commande,
                            /** Prochaine reservation attendue, dans les heures qui viennent. */
                            ReservationService.Reponse reservation) {
    }

    public record SallePlan(SalleReponse salle, List<TablePlan> tables) {
    }

    /** Plan de service : les salles et leurs tables, puis les commandes au comptoir. */
    public record Plan(List<SallePlan> salles, List<CommandeResume> sansTable,
                       /** Minutes d'attente avant l'alerte ; 0 : jamais. */
                       int delaiAlerteMinutes) {
    }

    // ---------------------------------------------------------- commandes

    public record Ouverture(
            Long tableId,
            @Size(max = 80) String libelle,
            @Min(1) @Max(200) Integer couverts,
            @Size(max = 255) String note,
            /** Session de caisse du poste, a laquelle la commande se rattache. */
            Long sessionId,
            /** Client attendu qui vient d'arriver. */
            Long reservationId) {
    }

    public record AjoutLigne(
            @NotNull Long articleId,
            @NotNull @Positive @jakarta.validation.constraints.DecimalMax("1000") BigDecimal quantite,
            @Size(max = 255) String note,
            @Size(max = 20) List<OptionsPlatService.@NotNull @Valid Demande> options) {

        public AjoutLigne(Long articleId, BigDecimal quantite, String note) {
            this(articleId, quantite, note, null);
        }
    }

    /** Modification d'une ligne pas encore envoyee. */
    public record ModificationLigne(
            @NotNull @Positive @jakarta.validation.constraints.DecimalMax("1000") BigDecimal quantite,
            @Size(max = 255) String note,
            /** Nul : options inchangees ; vide : toutes retirees. */
            @Size(max = 20) List<OptionsPlatService.@NotNull @Valid Demande> options) {
    }

    public record Informations(
            @Min(1) @Max(200) Integer couverts,
            @Size(max = 255) String note) {
    }

    public record Transfert(@NotNull Long tableId) {
    }

    public record Annulation(@Size(max = 255) String motif) {
    }

    public record LignePaiement(@NotNull Long ligneId, @NotNull @Positive BigDecimal quantite) {
    }

    /**
     * Reglement de tout ou partie de l'addition. Sans lignes, tout ce qui reste
     * a payer ; avec des lignes, le partage par convive (une quantite partielle
     * scinde la ligne).
     */
    public record Encaissement(
            List<@Valid LignePaiement> lignes,
            @PositiveOrZero BigDecimal remise,
            @NotNull ModePaiementPdv modePaiement,
            @PositiveOrZero BigDecimal montantRecu,
            @Size(max = 80) String referencePaiement,
            @Size(max = 150) String clientNom,
            /** Session de caisse choisie par le poste quand plusieurs sont ouvertes. */
            Long sessionId,
            /** Sejour de l'hotel (moyen « Note de chambre »). */
            Long sejourId) {

        public VenteDto.Reglement reglement() {
            return new VenteDto.Reglement(remise, modePaiement, montantRecu, referencePaiement, clientNom, sessionId, sejourId);
        }
    }

    public record LigneReponse(
            Long id, Long articleId, String libelle, BigDecimal prixUnitaire, BigDecimal quantite,
            BigDecimal total, String note, PostePreparation poste, LigneCommande.Statut statut,
            Integer envoi, Instant envoyeeLe, Instant preteLe, Instant servieLe,
            boolean payee, String annuleePar, LigneCommande.Origine origine,
            List<OptionChoisie> options,
            /** Options et note reunies, comme la cuisine les lit. */
            String consigne) {

        public static LigneReponse de(LigneCommande l) {
            return new LigneReponse(l.getId(), l.getArticle().getId(), l.getLibelle(), l.getPrixUnitaire(),
                    l.getQuantite(), montant(l.total()), l.getNote(), l.getPoste(), l.getStatut(),
                    l.getEnvoi(), l.getEnvoyeeLe(), l.getPreteLe(), l.getServieLe(),
                    l.getVente() != null, l.getAnnuleePar(), l.getOrigine(), l.getOptions(), l.consigne());
        }
    }

    public record TableCourte(Long id, String nom) {
    }

    public record CommandeResume(
            Long id, String numero, Long tableId, String repere, String serveurNom, Integer couverts,
            Commande.Statut statut, Instant ouverteLe, Instant additionLe,
            /** Somme des lignes envoyees, payees ou non. */
            BigDecimal total,
            BigDecimal resteAPayer,
            long aEnvoyer, long enPreparation, long pretes,
            /** Articles commandes par le client, en attente de validation. */
            long aValider,
            Commande.Appel appel, Instant appelLe,
            /** Passee dans la boutique en ligne. */
            boolean enLigne,
            /** Depuis quand le client attend d'etre servi ; nul s'il n'attend rien. */
            Instant attendDepuis,
            /** Tables jointes a celle de la commande. */
            List<TableCourte> tablesReunies) {

        /**
         * Table tenue par un autre serveur : le serveur la voit occupee, sans
         * le detail ni le montant de la commande.
         */
        public static CommandeResume masquee(Commande c) {
            return new CommandeResume(null, null, c.getTable() == null ? null : c.getTable().getId(),
                    c.repere(), c.getServeurNom(), null, c.getStatut(), c.getOuverteLe(), null,
                    BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0, 0, null, null, c.isEnLigne(), null, reunies(c));
        }

        public static CommandeResume de(Commande c) {
            BigDecimal total = BigDecimal.ZERO;
            BigDecimal reste = BigDecimal.ZERO;
            long aEnvoyer = 0;
            long enPreparation = 0;
            long pretes = 0;
            long aValider = 0;
            for (LigneCommande l : c.getLignes()) {
                if (l.getStatut().facturable()) {
                    total = total.add(l.total());
                }
                if (l.aPayer()) {
                    reste = reste.add(l.total());
                }
                switch (l.getStatut()) {
                    case PROPOSEE -> aValider++;
                    case BROUILLON -> aEnvoyer++;
                    case A_PREPARER, EN_PREPARATION -> enPreparation++;
                    case PRETE -> pretes++;
                    default -> {
                    }
                }
            }
            return new CommandeResume(c.getId(), c.getNumero(), c.getTable() == null ? null : c.getTable().getId(),
                    c.repere(), c.getServeurNom(), c.getCouverts(), c.getStatut(), c.getOuverteLe(),
                    c.getAdditionLe(), montant(total), montant(reste), aEnvoyer, enPreparation, pretes,
                    aValider, c.getAppelMotif(), c.getAppelLe(), c.isEnLigne(), attendDepuis(c), reunies(c));
        }

        private static List<TableCourte> reunies(Commande c) {
            return c.getTablesReunies().stream().map(t -> new TableCourte(t.getId(), t.getNom())).toList();
        }

        /**
         * L'article non servi le plus ancien, ou l'ouverture tant que rien n'est commande.
         * Apres l'addition, seul ce qui est commande depuis compte.
         */
        private static Instant attendDepuis(Commande c) {
            List<LigneCommande> lignes = c.getLignes().stream()
                    .filter(l -> l.getStatut() != LigneCommande.Statut.ANNULEE).toList();
            if (lignes.isEmpty()) {
                return c.getAdditionLe() == null ? c.getOuverteLe() : null;
            }
            return lignes.stream()
                    .filter(l -> l.getStatut() != LigneCommande.Statut.SERVIE)
                    .map(l -> l.getEnvoyeeLe() != null ? l.getEnvoyeeLe() : l.getCreeLe())
                    .filter(d -> d != null && (c.getAdditionLe() == null || d.isAfter(c.getAdditionLe())))
                    .min(java.util.Comparator.naturalOrder())
                    .orElse(null);
        }
    }

    public record CommandeDetail(CommandeResume resume, String note, Instant fermeeLe, List<LigneReponse> lignes) {

        public static CommandeDetail de(Commande c) {
            return new CommandeDetail(CommandeResume.de(c), c.getNote(), c.getFermeeLe(),
                    c.getLignes().stream().map(LigneReponse::de).toList());
        }
    }

    /** Resultat d'un encaissement : le ticket a imprimer et la commande a jour. */
    public record ResultatEncaissement(VenteDto.Ticket ticket, CommandeDetail commande) {
    }

    // ------------------------------------------------------- preparation

    public record LigneBon(Long id, String libelle, BigDecimal quantite, String note, LigneCommande.Statut statut) {

        public static LigneBon de(LigneCommande l) {
            return new LigneBon(l.getId(), l.getLibelle(), l.getQuantite(), l.consigne(), l.getStatut());
        }
    }

    /** Bon de preparation : les lignes d'un meme envoi pour un poste. */
    public record Bon(
            Long commandeId, String numero, String repere, String serveurNom, Integer couverts,
            int envoi, Instant envoyeLe, LigneCommande.Statut statut, List<LigneBon> lignes) {
    }

    /** Bon a faire avancer : celui d'un ecran de preparation, ou a defaut d'un poste (cuisine, bar). */
    public record AvancementBon(@NotNull Long commandeId, @NotNull Integer envoi, Long ecranId, PostePreparation poste) {
    }

    public record SelectionLignes(@NotEmpty List<Long> lignes) {
    }

    // ------------------------------------------------------------ reglages

    /** Chambre de l'hotel et le jeton de son code QR, pour l'impression. */
    public record ChambreQr(Long id, String numero, String etage, String jetonQr) {

        public static ChambreQr de(tg.parcauto.api.hotel.Chambre c) {
            return new ChambreQr(c.getId(), c.getNumero(), c.getEtage(), c.getJetonQr());
        }
    }

    public record Reglages(boolean qrActif, boolean qrValidation, @Size(max = 255) String messageAccueil,
                           @Min(0) @Max(600) Integer delaiAlerteMinutes) {

        public static Reglages de(ReglageRestauration r) {
            return new Reglages(r.isQrActif(), r.isQrValidation(), r.getMessageAccueil(), r.getDelaiAlerteMinutes());
        }
    }

    private static BigDecimal montant(BigDecimal valeur) {
        return valeur.setScale(2, RoundingMode.HALF_UP);
    }
}
