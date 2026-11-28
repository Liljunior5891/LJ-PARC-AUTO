package tg.parcauto.api.examen.epreuve;

/** Types de questions ; les deux derniers se corrigent a la main. */
public enum TypeQuestion {
    QCM_UNIQUE(true),
    QCM_MULTIPLE(true),
    VRAI_FAUX(true),
    REPONSE_COURTE(true),
    NUMERIQUE(true),
    APPARIEMENT(true),
    ORDRE(true),
    TEXTE_A_TROUS(true),
    REDACTION(false),
    FICHIER(false);

    private final boolean automatique;

    TypeQuestion(boolean automatique) {
        this.automatique = automatique;
    }

    /** Corrigee par le serveur a la remise de la copie. */
    public boolean isAutomatique() {
        return automatique;
    }
}
