package tg.parcauto.api.agence.tresorerie;

/** Origine d'une ecriture du registre. */
public enum NatureEcriture {

    OUVERTURE("Solde d'ouverture"),
    TRANSACTION("Transaction"),
    MOUVEMENT("Mouvement entre comptes"),
    REGULARISATION("Régularisation"),
    ANNULATION("Annulation"),
    DEPENSE("Dépense"),
    CREDIT("Crédit ou dette"),
    CARTE("Cartes prépayées"),
    COMMISSION("Versement de commissions"),
    APPORT("Apport de fonds");

    private final String libelle;

    NatureEcriture(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
