package tg.parcauto.api.plateforme.abonnement;

/** Ecriture refusee : l'abonnement a expire, l'entreprise est en lecture seule. */
public class AbonnementExpireException extends RuntimeException {

    public AbonnementExpireException() {
        this(false);
    }

    /** @param licence installation privee : c'est la licence qui a expire, pas un abonnement */
    public AbonnementExpireException(boolean licence) {
        super(licence
                ? "La licence de Nova a expire : l'application est en lecture seule. "
                        + "Contactez votre fournisseur pour la renouveler."
                : "Votre abonnement a expire : l'application est en lecture seule. "
                        + "Renouvelez-le depuis Mon abonnement pour reprendre la saisie.");
    }
}
