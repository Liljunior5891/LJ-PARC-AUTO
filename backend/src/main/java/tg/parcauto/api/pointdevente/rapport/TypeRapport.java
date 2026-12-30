package tg.parcauto.api.pointdevente.rapport;

/** Rapports du point de vente ; ceux de la restauration ne s'ouvrent qu'aux restaurants. */
public enum TypeRapport {

    VENTES("Commandes encaissees", "Ventes", true),
    VENTES_PRODUITS("Ventes par produit", "Ventes", true),
    VENTES_CATEGORIES("Ventes par categorie", "Ventes", true),
    VENTES_VENDEURS("Ventes par vendeur", "Ventes", true),
    VENTES_JOURS("Ventes par jour", "Ventes", true),
    PRODUITS("Liste des produits", "Stock", false),
    CATEGORIES("Liste des categories", "Stock", false),
    STOCK("Etat du stock", "Stock", false),
    FICHE_STOCK("Fiche de stock", "Stock", true, true),
    MOUVEMENTS("Mouvements de stock", "Stock", true),
    COMMANDES_FOURNISSEURS("Commandes fournisseurs", "Achats", true),
    DETTES_FOURNISSEURS("Dettes fournisseurs", "Achats", false),
    REGLEMENTS_FOURNISSEURS("Reglements fournisseurs", "Achats", true),
    DEPENSES("Depenses", "Depenses", true),
    DEPENSES_CATEGORIES("Depenses par categorie", "Depenses", true),
    RESULTAT("Compte de resultat (benefice net)", "Depenses", true),
    JOURNAL_CAISSE("Journal de caisse", "Tresorerie", true),
    JOURNAL_BANQUE("Journal de banque (compte de l'entreprise)", "Tresorerie", true),
    JOURNAL_FONDS_RESERVE("Journal du fonds de reserve", "Tresorerie", true),
    APPORTS("Apports de fonds des associes", "Tresorerie", true),
    VENTES_ASSOCIES("Ventes des produits associes", "Produits finances", true),
    COMPTES_SPECIAUX("Situation des comptes", "Produits finances", false),
    FINANCEURS("Part des financeurs", "Produits finances", false),
    RELEVE_COMPTES_SPECIAUX("Releve des comptes", "Produits finances", true),
    RETRAITS_FINANCEURS("Retraits et departs des financeurs", "Produits finances", true),
    CAISSES("Sessions de caisse", "Caisses", true),
    COMMANDES_TABLE("Commandes de table", "Restaurant", true),
    PREPARATION_BONS("Bons par ecran de preparation", "Restaurant", true, false, true),
    PREPARATION_PRODUITS("Produits par ecran de preparation", "Restaurant", true, false, true),
    INGREDIENTS("Consommation des ingredients", "Restaurant", true);

    private final String libelle;
    private final String famille;
    /** Faux pour un etat a l'instant (le stock), sans periode. */
    private final boolean periode;
    /** Vrai pour un rapport qui porte sur un seul produit (la fiche de stock). */
    private final boolean parArticle;
    /** Vrai pour un rapport qui porte sur un ecran de preparation (cuisine, bar...). */
    private final boolean parEcran;

    TypeRapport(String libelle, String famille, boolean periode) {
        this(libelle, famille, periode, false, false);
    }

    TypeRapport(String libelle, String famille, boolean periode, boolean parArticle) {
        this(libelle, famille, periode, parArticle, false);
    }

    TypeRapport(String libelle, String famille, boolean periode, boolean parArticle, boolean parEcran) {
        this.libelle = libelle;
        this.famille = famille;
        this.periode = periode;
        this.parArticle = parArticle;
        this.parEcran = parEcran;
    }

    public boolean isParEcran() {
        return parEcran;
    }

    /** Rapports propres aux bars et restaurants. */
    public boolean isRestauration() {
        return this == COMMANDES_TABLE || this == INGREDIENTS || parEcran;
    }

    /** Rapports des produits finances : seulement avec l'option des associes. */
    public boolean isProduitsFinances() {
        return "Produits finances".equals(famille);
    }

    /** Rapports d'achat filtrables par fournisseur. */
    public boolean isParFournisseur() {
        return this == COMMANDES_FOURNISSEURS || this == DETTES_FOURNISSEURS || this == REGLEMENTS_FOURNISSEURS;
    }

    public boolean isParArticle() {
        return parArticle;
    }

    public String getLibelle() {
        return libelle;
    }

    public String getFamille() {
        return famille;
    }

    public boolean isPeriode() {
        return periode;
    }
}
