import { DestroyRef } from '@angular/core';

/** Hauteur en dessous de laquelle un tableau n'est plus reduit : la page defile alors un peu. */
const HAUTEUR_MINIMALE = 280;
/** Air laisse sous la carte du tableau, jusqu'au bas de la fenetre. */
const MARGE_BASSE = 24;

/**
 * Defilement interne des tableaux (`.tableau-conteneur`) et des listes en cartes
 * (`.liste-defilante`), sur tous les ecrans : on defile dans la liste, pas la page.
 * <p>
 * Chaque tableau ou liste recoit la hauteur qui reste dans la fenetre sous
 * ce qui le precede (filtres, totaux), moins ce qui le suit dans sa carte
 * (pagination) : la page tient a l'ecran et seules les lignes defilent, sous un
 * entete de colonnes fige. La hauteur est recalculee quand le contenu change
 * (navigation, chargement des donnees, onglet de fiche) et quand la fenetre est
 * redimensionnee. Dans une fenetre modale, la regle CSS par defaut s'applique.
 */
export function activerDefilementTableaux(racine: HTMLElement, destroyRef: DestroyRef): void {
  let demande = 0;
  const planifier = () => {
    if (!demande) {
      demande = requestAnimationFrame(() => {
        demande = 0;
        ajuster(racine);
      });
    }
  };

  const observateur = new MutationObserver(planifier);
  // Les attributs aussi : un onglet ou un panneau affiche par une classe ne change pas toujours la taille de la page.
  observateur.observe(racine, { childList: true, subtree: true, characterData: true, attributes: true,
    attributeFilter: ['class', 'hidden', 'open'] });
  const redimensionnement = new ResizeObserver(planifier);
  redimensionnement.observe(racine);
  window.addEventListener('resize', planifier);
  planifier();

  destroyRef.onDestroy(() => {
    observateur.disconnect();
    redimensionnement.disconnect();
    window.removeEventListener('resize', planifier);
    cancelAnimationFrame(demande);
  });
}

function ajuster(racine: HTMLElement): void {
  racine.querySelectorAll<HTMLElement>('.liste-defilante, .tableau-conteneur').forEach((conteneur) => {
    // Dans une fenetre, ou pour une liste d'appoint a hauteur fixe, la regle CSS s'applique.
    if (conteneur.closest('.modale') || conteneur.classList.contains('hauteur-fixe')) {
      return;
    }
    const haut = conteneur.getBoundingClientRect().top + window.scrollY;
    const hauteur = Math.max(HAUTEUR_MINIMALE, window.innerHeight - haut - espaceSous(conteneur) - MARGE_BASSE);
    const valeur = `${Math.floor(hauteur)}px`;
    if (conteneur.style.maxHeight !== valeur) {
      conteneur.style.maxHeight = valeur;
    }
  });
}

/** Ce qui suit le tableau dans sa carte : elements freres, puis marge interne du parent. */
function espaceSous(conteneur: HTMLElement): number {
  let espace = 0;
  const bas = conteneur.getBoundingClientRect().bottom - 1;
  for (let frere = conteneur.nextElementSibling; frere; frere = frere.nextElementSibling) {
    const style = getComputedStyle(frere);
    // Ne compte que ce qui est sous le tableau (pas a cote, dans une grille) et ne defile pas lui-meme :
    // un second tableau a sa propre hauteur, la page defile jusqu'a lui.
    const dessous = frere.getBoundingClientRect().top >= bas;
    const defilant = frere.matches('.tableau-conteneur, .liste-defilante') || !!frere.querySelector('.tableau-conteneur, .liste-defilante');
    if (dessous && !defilant && style.position !== 'absolute' && style.position !== 'fixed') {
      espace += (frere as HTMLElement).offsetHeight + parseFloat(style.marginTop) + parseFloat(style.marginBottom);
    }
  }
  const parent = conteneur.parentElement;
  if (parent) {
    const style = getComputedStyle(parent);
    espace += parseFloat(style.paddingBottom) + parseFloat(style.borderBottomWidth);
  }
  return espace;
}
