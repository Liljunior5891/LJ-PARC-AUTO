import { Injectable, OnDestroy, computed, inject, signal } from '@angular/core';
import { CommandeEnLigne } from '../../../core/models/marketplace';
import { OperationService } from '../../../core/operation/operation.service';
import { PdvService } from '../../../core/services/pdv.service';
import { AvisCaisse } from './avis-caisse';
import { CatalogueCaisse } from './catalogue-caisse';
import { ClientCaisse } from './client-caisse';
import { LignePanier } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';

/** Commandes de la boutique en ligne : elles arrivent a la caisse, qui les accepte puis les encaisse. */
@Injectable()
export class CommandesEnLigneCaisse implements OnDestroy {
  private readonly service = inject(PdvService);
  private readonly operation = inject(OperationService);
  private readonly panier = inject(PanierCaisse);
  private readonly client = inject(ClientCaisse);
  private readonly catalogue = inject(CatalogueCaisse);
  private readonly avis = inject(AvisCaisse);

  readonly fenetre = signal(false);
  readonly commandes = signal<CommandeEnLigne[]>([]);
  readonly nouvelles = computed(() => this.commandes().filter((c) => c.statut === 'NOUVELLE').length);
  /** Commande chargee dans le panier : le ticket la reglera et la clora. */
  readonly chargee = signal<CommandeEnLigne | null>(null);
  motifRefus = '';
  readonly refusEnCours = signal<number | null>(null);
  private minuterie?: ReturnType<typeof setInterval>;

  /** Lit les commandes, puis les relit regulierement tant que la caisse est ouverte. */
  suivre(): void {
    this.lire();
    this.minuterie = setInterval(() => this.lire(), 30_000);
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
  }

  lire(): void {
    this.service.commandesEnLigne().subscribe({
      next: (commandes) => this.commandes.set(commandes),
      error: () => this.commandes.set([])
    });
  }

  async avancer(commande: CommandeEnLigne, statut: 'CONFIRMEE' | 'PRETE' | 'EN_LIVRAISON' | 'ANNULEE'): Promise<void> {
    const libelle = {
      CONFIRMEE: 'Accepter',
      PRETE: 'Marquer prete',
      EN_LIVRAISON: 'Mettre en livraison',
      ANNULEE: 'Refuser'
    }[statut];
    const accepte = await this.operation.demander({
      titre: `${libelle} la commande ${commande.numero} ?`,
      message: statut === 'ANNULEE' ? 'Le client verra le refus sur son lien de suivi.' : undefined,
      libelleAction: libelle,
      danger: statut === 'ANNULEE'
    });
    if (!accepte) {
      return;
    }
    this.avis.erreur.set(null);
    this.service.changerStatutEnLigne(commande.id, statut, statut === 'ANNULEE' ? this.motifRefus.trim() || undefined : undefined)
      .subscribe({
        next: () => {
          this.refusEnCours.set(null);
          this.motifRefus = '';
          this.lire();
        },
        error: (e) => this.avis.erreur.set(this.avis.message(e, 'Operation impossible.'))
      });
  }

  /** Remise au client : la commande passe dans le panier. Faux si un produit n'est plus vendu a la caisse. */
  charger(commande: CommandeEnLigne): boolean {
    const lignes: LignePanier[] = [];
    for (const l of commande.lignes) {
      const article = this.catalogue.article(l.articleId);
      if (!article) {
        this.avis.erreur.set(`${l.libelle} n'est plus au catalogue de la caisse : encaissez cette commande a la main.`);
        return false;
      }
      lignes.push({ article, quantite: l.quantite });
    }
    this.panier.lignes.set(lignes);
    this.panier.remise.set(0);
    this.client.nom = commande.clientNom;
    this.chargee.set(commande);
    this.fenetre.set(false);
    return true;
  }

  /** La commande chargee est encaissee : la liste se relit. */
  terminer(): void {
    if (this.chargee()) {
      this.chargee.set(null);
      this.lire();
    }
  }
}
