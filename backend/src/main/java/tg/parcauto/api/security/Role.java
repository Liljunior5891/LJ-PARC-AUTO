package tg.parcauto.api.security;

/**
 * Profils utilisateurs de l'application.
 * <p>
 * Deux profils portent l'exploitation : l'administrateur, qui gere en plus les
 * comptes, et le gestionnaire de parc, qui conduit l'activite au quotidien. Le
 * profil chauffeur reste defini pour les actions de terrain.
 */
public enum Role {

    /** Exploitant de la plateforme : gere les entreprises abonnees, sans acces a leurs donnees. */
    SUPER_ADMIN("Administrateur plateforme"),
    /** Acces complet a son entreprise : comptes, modules et parametrage. */
    ADMIN("Administrateur"),
    /** Camions, chauffeurs, exploitation, finances, GPS et maintenance. */
    GESTIONNAIRE_PARC("Gestionnaire de parc"),
    /** Compte de terrain : missions personnelles, livraisons, incidents. */
    CHAUFFEUR("Chauffeur"),
    /** Point de vente : articles, stock, caisse, annulations et rapports. */
    GERANT("Gerant de boutique"),
    /** Point de vente : encaissement des ventes sur sa propre session de caisse. */
    CAISSIER("Caissier"),
    /** Bar / restaurant : tables, prise de commande et encaissement des additions. */
    SERVEUR("Serveur"),
    /** Bar / restaurant : ecrans de la cuisine et du bar. */
    PREPARATEUR("Cuisinier / Barman"),
    /** Quincaillerie avec entrepots : sert les bons de retrait et les transferts de ses lieux, sans voir les prix. */
    MAGASINIER("Magasinier"),
    /**
     * Point de vente (option « benefices des associes ») : ne voit que sa propre part
     * de la marge des produits auxquels il est rattache. Pour d'autres ecrans,
     * l'administrateur lui ajoute d'autres profils.
     */
    ASSOCIE("Associe"),
    /** Agences multiservices : controle les agences qui lui sont confiees (annulations, mouvements, clotures). */
    SUPERVISEUR_AGENCE("Superviseur d'agence"),
    /** Agences multiservices : saisit les operations de son agence sur sa propre caisse. */
    CAISSIER_AGENCE("Caissier d'agence"),
    /** Nova Examen : cree et suit les examens des classes et matieres qui lui sont confiees. */
    PROF("Professeur"),
    /** Nova Examen : surveille les examens en cours (sorties, deblocage des copies, temps ajoute). */
    SURVEILLANT("Surveillant"),
    /** Nova Examen : corrige les copies des examens. */
    CORRECTEUR("Correcteur"),
    /** Paie et RH : fiches du personnel, avances, bulletins et leur paiement. */
    RESPONSABLE_RH("Responsable RH"),
    /** Comptabilite : ecritures, etats, TVA et rapprochement. */
    COMPTABLE("Comptable"),
    /** Module Ecole : inscriptions, scolarite et encaissements, absences. */
    SECRETARIAT_ECOLE("Secretariat de l'ecole"),
    /** Hotellerie : reservations, arrivees, departs, notes des sejours et encaissements. */
    RECEPTIONNISTE("Receptionniste"),
    /** Hotellerie : etat des chambres, menage et maintenance. */
    GOUVERNANTE("Gouvernante");

    private final String libelle;

    Role(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    public String authority() {
        return "ROLE_" + name();
    }
}
