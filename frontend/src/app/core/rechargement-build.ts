import { NavigationError } from '@angular/router';

const CLE = 'nova.rechargement-build';

/** Messages des navigateurs quand le fichier d'un ecran n'existe plus (ou que le serveur renvoie la page HTML a sa place). */
const ECRAN_INTROUVABLE = /dynamically imported module|Importing a module script failed|error loading dynamically|Loading chunk|MIME type/i;

export function estEcranIntrouvable(erreur: unknown): boolean {
  return ECRAN_INTROUVABLE.test(String((erreur as Error)?.message ?? erreur));
}

/**
 * Apres un deploiement, un onglet reste sur l'ancien build : l'ecran qu'il n'avait pas encore
 * ouvert a disparu du serveur. On recharge alors la page vers l'adresse demandee, une seule fois
 * par adresse pour ne jamais boucler si l'erreur a une autre cause.
 */
export function rechargerSiEcranIntrouvable(e: NavigationError): void {
  if (!estEcranIntrouvable(e.error) || sessionStorage.getItem(CLE) === e.url) {
    return;
  }
  sessionStorage.setItem(CLE, e.url);
  location.assign(e.url);
}
