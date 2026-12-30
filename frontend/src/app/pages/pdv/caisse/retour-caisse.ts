import { Injectable, computed, inject, signal } from '@angular/core';
import { RetourClient } from '../../../core/models/materiaux';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { AvisCaisse } from './avis-caisse';
import { CatalogueCaisse } from './catalogue-caisse';
import { ClientCaisse } from './client-caisse';
import { PanierCaisse } from './panier-caisse';

/** Retour ou echange saisi a la caisse : son avoir paie le panier une fois valide. */
@Injectable()
export class RetourCaisse {
  private readonly service = inject(MateriauxService);
  private readonly catalogue = inject(CatalogueCaisse);
  private readonly sessions = inject(SessionTravailService);
  private readonly client = inject(ClientCaisse);
  private readonly panier = inject(PanierCaisse);
  private readonly avis = inject(AvisCaisse);

  readonly fenetre = signal(false);
  readonly echange = signal<RetourClient | null>(null);

  /** Le retour valide du client choisi a laisse un avoir : « Compte client » est propose d'office. */
  readonly avoirAppliquable = computed(() => {
    const r = this.echange();
    return !!r && r.statut === 'VALIDE' && this.client.fiche()?.id === r.clientId && this.client.soldeDepot() > 0;
  });

  /** Retour enregistre depuis la caisse : valide, l'echange se poursuit sur le panier. */
  enregistre(r: RetourClient): void {
    this.fenetre.set(false);
    this.suivre(r);
  }

  /** Le gerant a-t-il valide le retour en attente ? */
  verifier(): void {
    const r = this.echange();
    if (!r) {
      return;
    }
    this.service.retoursDeLaVente(r.venteId).subscribe({
      next: (liste) => {
        const maj = liste.find((x) => x.id === r.id);
        if (maj) {
          this.suivre(maj);
        }
      },
      error: (e) => this.avis.signaler(this.avis.message(e, 'Lecture du retour impossible.'))
    });
  }

  private suivre(r: RetourClient): void {
    this.echange.set(r);
    if (r.statut === 'VALIDE') {
      // Ce qui est rendu se revend aussitot : stock des tuiles et total de la caisse a jour.
      this.catalogue.charger();
      this.sessions.rafraichir();
    }
    if (r.statut === 'VALIDE' && r.montantAvoir > 0) {
      this.reprendreClient(r.clientId);
    }
  }

  /** Le client du retour devient celui de la vente, avec son avoir a jour. */
  private reprendreClient(id: number): void {
    this.service.client(id).subscribe({
      next: (c) => {
        if (this.client.fiche()?.id === c.id) {
          this.client.fiche.set(c);
          return;
        }
        this.client.choisir(c);
        this.panier.modifie.set(true);
        this.avis.focusDemande.next();
      }
    });
  }
}
