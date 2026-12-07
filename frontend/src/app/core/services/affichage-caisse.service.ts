import { Injectable, signal } from '@angular/core';

const CLE_COMPACTE = 'nova.caisse.compacte';
const CLE_SOMBRE = 'nova.caisse.sombre';
const CLE_IMPRESSION = 'nova.caisse.impression-auto';
/** Pose quand l'utilisateur quitte le plein ecran : on ne le lui impose plus avant la prochaine connexion. */
const CLE_PLEIN_ECRAN_QUITTE = 'nova.caisse.plein-ecran-quitte';

/**
 * Affichage de l'ecran de caisse, retenu sur chaque poste : menu replie en une
 * barre fine (mode caisse), theme sombre (actifs par defaut), impression
 * automatique du recu (a activer) et plein ecran automatique de la caisse.
 */
@Injectable({ providedIn: 'root' })
export class AffichageCaisseService {
  readonly compacte = signal(lire(CLE_COMPACTE, true));
  readonly sombre = signal(lire(CLE_SOMBRE, true));
  /** Le recu s'imprime seul a chaque vente : un clic de moins par client. */
  readonly impressionAuto = signal(lire(CLE_IMPRESSION, false));

  basculerCompacte(): void {
    this.compacte.update((v) => !v);
    ecrire(CLE_COMPACTE, this.compacte());
  }

  basculerImpressionAuto(): void {
    this.impressionAuto.update((v) => !v);
    ecrire(CLE_IMPRESSION, this.impressionAuto());
  }

  /**
   * Passe en plein ecran si l'utilisateur ne l'a pas quitte depuis sa connexion.
   * Le navigateur ne l'accorde que pendant un geste (clic, touche) : a appeler depuis l'un d'eux.
   */
  entrerPleinEcran(): void {
    if (document.fullscreenElement || !document.fullscreenEnabled || pleinEcranQuitte()) {
      return;
    }
    void document.documentElement.requestFullscreen?.().catch(() => undefined);
  }

  /** L'utilisateur a quitte le plein ecran (Echap ou bouton) : on le laisse ainsi jusqu'a la prochaine connexion. */
  noterPleinEcranQuitte(): void {
    try {
      sessionStorage.setItem(CLE_PLEIN_ECRAN_QUITTE, '1');
    } catch {
      // Stockage indisponible : le plein ecran sera repropose au prochain geste.
    }
  }

  /** Nouvelle connexion, ou retour volontaire au plein ecran : il redevient automatique. */
  reprendrePleinEcran(): void {
    try {
      sessionStorage.removeItem(CLE_PLEIN_ECRAN_QUITTE);
    } catch {
      // Rien a effacer.
    }
  }

  basculerSombre(): void {
    this.sombre.update((v) => !v);
    ecrire(CLE_SOMBRE, this.sombre());
  }
}

/** Ecrans d'encaissement ouverts en plein ecran : caisse boutique et comptoir du restaurant. */
export function ecranDeCaisse(url: string): boolean {
  const chemin = url.split(/[?#]/)[0];
  return chemin === '/pdv/caisse' || chemin === '/pdv/comptoir';
}

function pleinEcranQuitte(): boolean {
  try {
    return sessionStorage.getItem(CLE_PLEIN_ECRAN_QUITTE) === '1';
  } catch {
    return false;
  }
}

function lire(cle: string, defaut: boolean): boolean {
  try {
    const valeur = localStorage.getItem(cle);
    return valeur === null ? defaut : valeur === '1';
  } catch {
    return defaut;
  }
}

function ecrire(cle: string, valeur: boolean): void {
  try {
    localStorage.setItem(cle, valeur ? '1' : '0');
  } catch {
    // Stockage indisponible (navigation privee) : le choix vaut pour la session.
  }
}
