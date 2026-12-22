package tg.parcauto.api.plateforme.module;

import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.security.Role;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Catalogue des modules de la plateforme.
 * <p>
 * Chaque entreprise active ceux dont elle a besoin. Un module encore en
 * preparation figure au catalogue pour etre annonce, mais ne peut pas etre
 * active tant que {@code disponible} est faux.
 * <p>
 * Chaque module nomme aussi les profils qui y ont acces : un caissier ne voit
 * pas le parc, un chauffeur ne voit pas la caisse, meme si l'entreprise a
 * active les deux. L'administrateur de l'entreprise accede a tout.
 * <p>
 * Un module peut se decliner en variantes, choisies par l'entreprise a
 * l'activation : le point de vente d'une boutique n'a pas les ecrans d'un
 * restaurant (tables, commandes, cuisine). La premiere variante est celle par
 * defaut.
 * <p>
 * Ajouter un module : une constante ici, puis {@link ModuleRequis} sur ses
 * controleurs et une entree dans le catalogue de l'interface.
 */
public enum ModuleApplicatif {

    GESTION_PARC(
            "Gestion de parc",
            "Vehicules, chauffeurs, locations, missions, finances, GPS, maintenance et pilotage de la rentabilite.",
            true,
            EnumSet.of(Role.ADMIN, Role.GESTIONNAIRE_PARC, Role.CHAUFFEUR),
            List.of()),
    POINT_DE_VENTE(
            "Point de vente",
            "Caisse, articles et codes-barres, stock, commandes, sessions de caisse et chiffre d'affaires du jour.",
            true,
            EnumSet.of(Role.ADMIN, Role.GERANT, Role.CAISSIER, Role.SERVEUR, Role.PREPARATEUR, Role.MAGASINIER,
                    Role.ASSOCIE),
            List.of(
                    new Variante("BOUTIQUE", "Boutique / commerce",
                            "Caisse rapide au comptoir : douchette, panier et recu."),
                    new Variante("RESTAURATION", "Bar, restaurant, cafe",
                            "Plan de salle, commandes par table, ecrans cuisine et bar, additions."),
                    new Variante("MATERIAUX", "Commerce general & distribution",
                            "Grande boutique avec magasins et entrepots : comptes clients et vente a credit, "
                                    + "fournisseurs et dettes, devis, facture A4 et vente au sac, a la tonne ou au carton."))),
    MARKETPLACE(
            "Marketplace",
            "Boutique en ligne et place de marche : vos produits, vos vehicules a louer, "
                    + "commandes payees au retrait, a la livraison ou par mobile money.",
            true,
            // Gerant (point de vente) et gestionnaire de parc (demandes de location) y travaillent aussi.
            EnumSet.of(Role.ADMIN, Role.GERANT, Role.GESTIONNAIRE_PARC),
            List.of()),
    AGENCES(
            "Agences multiservices",
            "Mobile Money, transferts d'argent, services financiers et cartes prepayees : soldes cash et virtuels "
                    + "par agence, commissions, clotures et tresorerie centralisee.",
            true,
            EnumSet.of(Role.ADMIN, Role.SUPERVISEUR_AGENCE, Role.CAISSIER_AGENCE),
            List.of()),
    PRESENCE(
            "Gestion de presence",
            "Pointage des arrivees par code QR et PIN, depuis le telephone ou une borne : retards, absents "
                    + "et historique de chaque employe.",
            true,
            EnumSet.of(Role.ADMIN, Role.GERANT, Role.GESTIONNAIRE_PARC, Role.SUPERVISEUR_AGENCE),
            List.of()),
    EXAMEN(
            "Nova Examen",
            "Examens en ligne surveilles : etablissements, classes, profs et eleves, tous types de questions, "
                    + "passation sur PC ou telephone avec detection des sorties, filigrane et reponses gardees hors ligne.",
            true,
            EnumSet.of(Role.ADMIN, Role.PROF, Role.SURVEILLANT, Role.CORRECTEUR),
            List.of()),
    PAIE(
            "Paie et RH",
            "Fiches du personnel, salaires et primes, avances, bulletins de paie avec CNSS et IRPP calcules, "
                    + "absences et retards de la presence proposes en retenue, paiement des salaires.",
            true,
            EnumSet.of(Role.ADMIN, Role.RESPONSABLE_RH),
            List.of()),
    COMPTABILITE(
            "Comptabilite",
            "Comptabilite SYSCOHADA tenue toute seule : ventes, achats, depenses, reglements et salaires passent leurs "
                    + "ecritures des leur validation. Journaux, grand livre, balance, bilan, compte de resultat, TVA, "
                    + "cloture des mois et rapprochement bancaire.",
            true,
            EnumSet.of(Role.ADMIN, Role.COMPTABLE),
            List.of()),
    ECOLE(
            "Ecole et universite",
            "Inscriptions et scolarite avec echeancier et recus, notes et bulletins (moyennes, rangs, UE et credits), "
                    + "absences et discipline, emploi du temps, espace parent et messages WhatsApp.",
            true,
            EnumSet.of(Role.ADMIN, Role.PROF, Role.SURVEILLANT, Role.SECRETARIAT_ECOLE),
            List.of(
                    new Variante("ECOLE", "Ecole, college, lycee",
                            "Trimestres, devoirs et compositions, moyennes avec coefficients, rangs et passage en classe superieure."),
                    new Variante("UNIVERSITE", "Universite, grande ecole",
                            "Systeme LMD : semestres, unites d'enseignement, credits acquis et compensation."))),
    HOTEL(
            "Hotellerie",
            "Chambres et tarifs par saison, planning, reservations a la reception ou en ligne avec acompte, arrivees "
                    + "et departs, note du sejour (restaurant et vehicules sur la chambre), menage et maintenance.",
            true,
            EnumSet.of(Role.ADMIN, Role.RECEPTIONNISTE, Role.GOUVERNANTE),
            List.of());

    /** Declinaison d'un module, choisie par l'entreprise. */
    public record Variante(String code, String libelle, String description) {
    }

    private final String libelle;
    private final String description;
    private final boolean disponible;
    private final Set<Role> profils;
    private final List<Variante> variantes;

    ModuleApplicatif(String libelle, String description, boolean disponible, Set<Role> profils,
                     List<Variante> variantes) {
        this.libelle = libelle;
        this.description = description;
        this.disponible = disponible;
        this.profils = profils;
        this.variantes = variantes;
    }

    public String getLibelle() {
        return libelle;
    }

    public String getDescription() {
        return description;
    }

    public boolean isDisponible() {
        return disponible;
    }

    /** Profils autorises a travailler dans le module. */
    public Set<Role> getProfils() {
        return profils;
    }

    public List<Variante> getVariantes() {
        return variantes;
    }

    /** Variante retenue si l'entreprise n'en choisit pas ; vide pour un module sans variante. */
    public Optional<String> varianteParDefaut() {
        return variantes.stream().findFirst().map(Variante::code);
    }

    /**
     * Valide la variante demandee. Nulle, c'est la variante par defaut ; un
     * module sans variante n'en accepte aucune.
     */
    public String varianteValide(String demandee) {
        if (demandee == null || demandee.isBlank()) {
            return varianteParDefaut().orElse(null);
        }
        return variantes.stream()
                .map(Variante::code)
                .filter(code -> code.equals(demandee.trim()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        "Type d'activite inconnu pour le module " + libelle + " : " + demandee));
    }
}
