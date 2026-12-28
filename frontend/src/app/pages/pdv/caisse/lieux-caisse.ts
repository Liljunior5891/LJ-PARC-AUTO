import { Injectable, computed, inject, signal } from '@angular/core';
import { BonRetrait, DisponibiliteLieu, LieuCourt } from '../../../core/models/lieux';
import { LieuxService } from '../../../core/services/lieux.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { AvisCaisse } from './avis-caisse';
import { CommandesEnLigneCaisse } from './commandes-en-ligne-caisse';
import { LignePanier, arrondi, enBase, unitesDeBase } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';
import { ReglagesCaisse } from './reglages-caisse';
import { StockCaisse } from './stock-caisse';

/** Part d'une ligne retiree dans un lieu : quantite de la ligne, et ce qui en est emporte tout de suite. */
export interface PartLieu {
  lieuId: number;
  quantite: number | null;
  emporte: number | null;
}

/** Magasins et entrepots : chaque ligne se retire dans un ou plusieurs lieux, le client part avec un bon. */
@Injectable()
export class LieuxCaisse {
  private readonly service = inject(LieuxService);
  private readonly session = inject(SessionTravailService).courante;
  private readonly panier = inject(PanierCaisse);
  private readonly stock = inject(StockCaisse);
  private readonly reglages = inject(ReglagesCaisse);
  private readonly enLigne = inject(CommandesEnLigneCaisse);
  private readonly avis = inject(AvisCaisse);

  /** Le choix des lieux s'applique, sauf a une commande en ligne, remise en une fois au comptoir. */
  readonly choix = computed(() => this.service.actif() && !this.enLigne.chargee());
  readonly tous = computed(() => this.service.etat()?.lieux ?? []);
  /** Magasin de la caisse : le seul lieu d'ou le client emporte tout de suite. */
  readonly magasin = signal<LieuCourt | null>(null);
  private readonly disponibilites = signal<DisponibiliteLieu[]>([]);
  /** Repartition de chaque ligne entre les lieux (une part par lieu, au moins une). */
  private readonly parts = signal<Record<string, PartLieu[]>>({});
  /** Bons de la derniere vente. */
  readonly bonsRetrait = signal<BonRetrait[]>([]);

  /** Produits du panier qui se retirent dans un lieu (ceux dont le stock est suivi). */
  readonly lignes = computed(() => this.panier.lignes().filter((l) => l.article.suiviStock));

  /** Lieu commun a toutes les lignes, ou null quand elles se retirent dans des lieux differents. */
  readonly commun = computed(() => {
    const lignes = this.lignes();
    if (lignes.some((l) => this.partsDe(l).length !== 1)) {
      return null;
    }
    const ids = new Set(lignes.map((l) => this.lieuLigne(l)));
    return ids.size === 1 ? [...ids][0] ?? null : null;
  });

  /**
   * Ce qui empeche d'encaisser avec la repartition actuelle, ou null : chaque lieu a la marchandise
   * (sauf vente sur arrivage) et on n'emporte que depuis le magasin de la caisse.
   */
  readonly probleme = computed<string | null>(() => {
    const lignes = this.lignes();
    const parLieu = new Map<string, number>();
    for (const l of lignes) {
      const parts = this.partsDe(l);
      if (parts.length === 0 || parts.some((p) => !p.lieuId)) {
        return `Choisissez le lieu de retrait de ${l.article.nom}.`;
      }
      if (new Set(parts.map((p) => p.lieuId)).size < parts.length) {
        return `${l.article.nom} : le meme lieu est choisi deux fois.`;
      }
      if (parts.some((_, i) => this.quantitePart(l, i) <= 0)) {
        return `${l.article.nom} : chaque lieu doit avoir une quantite.`;
      }
      const reste = this.resteARepartir(l);
      if (reste !== 0) {
        return `${l.article.nom} : ${reste > 0 ? 'il reste ' + reste + ' a repartir' : 'la repartition depasse la quantite vendue de ' + -reste}.`;
      }
      parts.forEach((p, i) => {
        const c = `${l.article.id}:${p.lieuId}`;
        parLieu.set(c, (parLieu.get(c) ?? 0) + this.quantitePart(l, i) * (l.conditionnement?.coefficient ?? 1));
      });
      if (parts.some((p, i) => (p.emporte ?? 0) < 0 || (p.emporte ?? 0) > this.maximumEmportePart(l, i))) {
        return `${l.article.nom} : la quantite emportee depasse ce qui est disponible au comptoir.`;
      }
    }
    if (!this.reglages.valeurs()?.venteSurArrivage && !this.stock.confirme()) {
      for (const [c, besoin] of parLieu) {
        const [articleId, lieuId] = c.split(':').map(Number);
        if (arrondi(besoin) > this.dispoAuLieu(articleId, lieuId)) {
          const nom = lignes.find((l) => l.article.id === articleId)?.article.nom ?? '';
          const lieu = this.tous().find((x) => x.id === lieuId)?.nom ?? '';
          return `${lieu} n'a pas assez de ${nom} (${this.dispoAuLieu(articleId, lieuId)} disponible).`;
        }
      }
    }
    return null;
  });

  /** Lit le magasin de la caisse et les stocks, puis propose un lieu pour chaque ligne. */
  preparer(): void {
    const session = this.session();
    this.bonsRetrait.set([]);
    const articles = [...new Set(this.lignes().map((l) => l.article.id))];
    if (!session || articles.length === 0) {
      return;
    }
    this.service.lieuDeCaisse(session.caisseId).subscribe({
      next: (magasin) => {
        this.magasin.set(magasin);
        this.service.disponibilites(articles).subscribe({
          next: (d) => {
            this.disponibilites.set(d);
            const parts: Record<string, PartLieu[]> = {};
            for (const l of this.lignes()) {
              parts[this.panier.cleLigne(l)] = this.proposerParts(l, magasin.id);
            }
            this.parts.set(parts);
          },
          error: () => this.avis.erreur.set('Lecture du stock des lieux impossible.')
        });
      },
      error: () => this.avis.erreur.set('Lecture du magasin de la caisse impossible.')
    });
  }

  /** Tout le panier part du magasin de la caisse, sans repartition. */
  toutAuMagasin(): boolean {
    return this.lignes().every((l) => this.partsDe(l).length <= 1 && this.lieuLigne(l) === this.magasin()?.id);
  }

  lireBons(venteId: number): void {
    this.bonsRetrait.set([]);
    if (this.service.actif()) {
      this.service.retraitsDeLaVente(venteId).subscribe({ next: (b) => this.bonsRetrait.set(b) });
    }
  }

  /**
   * Au comptoir s'il a tout, sinon le premier lieu qui a tout ; si aucun lieu n'a tout,
   * la ligne se repartit d'elle-meme : le comptoir d'abord, puis les autres lieux.
   */
  private proposerParts(l: LignePanier, magasinId: number): PartLieu[] {
    const coef = l.conditionnement?.coefficient ?? 1;
    const enUnite = (n: number) => Math.floor((Math.max(0, n) / coef) * 1000) / 1000;
    const dispo = (lieuId: number) => enUnite(this.dispoAuLieu(l.article.id, lieuId));
    if (dispo(magasinId) >= l.quantite) {
      return [{ lieuId: magasinId, quantite: l.quantite, emporte: l.quantite }];
    }
    const ordre = [magasinId, ...this.tous().map((x) => x.id).filter((id) => id !== magasinId)];
    const entier = ordre.find((id) => dispo(id) >= l.quantite);
    if (entier !== undefined) {
      return [{ lieuId: entier, quantite: l.quantite, emporte: 0 }];
    }
    const parts: PartLieu[] = [];
    let reste = l.quantite;
    const prendre = (id: number, quantite: number) => {
      const pris = Math.min(reste, quantite);
      if (pris <= 0) {
        return;
      }
      const part = parts.find((x) => x.lieuId === id);
      if (part) {
        part.quantite = arrondi((part.quantite ?? 0) + pris);
        part.emporte = id === magasinId ? part.quantite : 0;
      } else {
        parts.push({ lieuId: id, quantite: arrondi(pris), emporte: id === magasinId ? arrondi(pris) : 0 });
      }
      reste = arrondi(reste - pris);
    };
    // D'abord le stock libre de chaque lieu...
    for (const id of ordre) {
      prendre(id, dispo(id));
    }
    // ... puis, la vente etant confirmee, ce qui est reserve pour d'autres clients.
    if (reste > 0 && this.stock.confirme()) {
      for (const id of ordre) {
        prendre(id, enUnite(this.stockAuLieu(l.article.id, id) - Math.max(0, this.dispoAuLieu(l.article.id, id))));
      }
    }
    // Pas assez nulle part (vente sur arrivage) : le reste attend au premier lieu.
    if (reste > 0) {
      if (parts.length) {
        parts[0].quantite = arrondi((parts[0].quantite ?? 0) + reste);
      } else {
        parts.push({ lieuId: magasinId, quantite: l.quantite, emporte: 0 });
      }
    }
    return parts;
  }

  partsDe(l: LignePanier): PartLieu[] {
    return this.parts()[this.panier.cleLigne(l)] ?? [];
  }

  /** Lieu de la premiere part : celui de toute la ligne quand elle n'est pas repartie. */
  lieuLigne(l: LignePanier): number {
    return this.partsDe(l)[0]?.lieuId;
  }

  /** Quantite d'une part ; une seule part couvre toute la ligne. */
  quantitePart(l: LignePanier, index: number): number {
    const parts = this.partsDe(l);
    return parts.length === 1 ? l.quantite : parts[index]?.quantite ?? 0;
  }

  /** Quantite encore a placer dans un lieu (negative si la repartition depasse). */
  resteARepartir(l: LignePanier): number {
    const parts = this.partsDe(l);
    return arrondi(l.quantite - parts.reduce((s, _, i) => s + this.quantitePart(l, i), 0));
  }

  /** Total emporte tout de suite pour la ligne, toutes parts confondues. */
  emporteLieux(l: LignePanier): number {
    return arrondi(this.partsDe(l).reduce((s, p) => s + (p.emporte ?? 0), 0));
  }

  private modifierParts(l: LignePanier, maj: (parts: PartLieu[]) => PartLieu[]): void {
    this.parts.update((v) => ({ ...v, [this.panier.cleLigne(l)]: maj((v[this.panier.cleLigne(l)] ?? []).map((p) => ({ ...p }))) }));
  }

  changerLieuPart(l: LignePanier, index: number, lieuId: number): void {
    this.modifierParts(l, (parts) => {
      parts[index].lieuId = lieuId;
      parts[index].emporte = lieuId === this.magasin()?.id ? this.maximumEmportePartAu(l, lieuId, this.quantitePart(l, index)) : 0;
      return parts;
    });
  }

  changerQuantitePart(l: LignePanier, index: number, quantite: number | null): void {
    this.modifierParts(l, (parts) => {
      parts[index].quantite = quantite;
      const max = this.maximumEmportePartAu(l, parts[index].lieuId, quantite ?? 0);
      if ((parts[index].emporte ?? 0) > max) {
        parts[index].emporte = max;
      }
      return parts;
    });
  }

  changerEmportePart(l: LignePanier, index: number, valeur: number | null): void {
    this.modifierParts(l, (parts) => {
      parts[index].emporte = valeur;
      return parts;
    });
  }

  /** Ajoute un lieu a la ligne, avec ce qui reste a repartir, dans un lieu qui a encore du stock. */
  ajouterPart(l: LignePanier): void {
    this.modifierParts(l, (parts) => {
      if (parts.length === 1) {
        parts[0].quantite = l.quantite;
      }
      const pris = new Set(parts.map((p) => p.lieuId));
      const libres = this.tous().filter((x) => !pris.has(x.id));
      const lieu = libres.find((x) => this.dispoAuLieu(l.article.id, x.id) > 0) ?? libres[0];
      if (!lieu) {
        return parts;
      }
      const reste = Math.max(0, arrondi(l.quantite - parts.reduce((s, p) => s + (p.quantite ?? 0), 0)));
      parts.push({ lieuId: lieu.id, quantite: reste || null, emporte: 0 });
      return parts;
    });
  }

  retirerPart(l: LignePanier, index: number): void {
    this.modifierParts(l, (parts) => {
      parts.splice(index, 1);
      if (parts.length === 1) {
        parts[0].quantite = l.quantite;
      }
      return parts;
    });
  }

  /** Un lieu de plus est possible : il en reste un qui n'est pas deja choisi pour la ligne. */
  peutAjouterPart(l: LignePanier): boolean {
    return this.partsDe(l).length < this.tous().length;
  }

  maximumEmportePart(l: LignePanier, index: number): number {
    const part = this.partsDe(l)[index];
    return part ? this.maximumEmportePartAu(l, part.lieuId, this.quantitePart(l, index)) : 0;
  }

  /** On n'emporte que ce qui est au magasin de la caisse ; ailleurs, tout part avec le bon de retrait. */
  private maximumEmportePartAu(l: LignePanier, lieuId: number, quantite: number): number {
    if (lieuId !== this.magasin()?.id) {
      return 0;
    }
    const dispo = this.stock.confirme() ? this.stockAuLieu(l.article.id, lieuId) : this.dispoAuLieu(l.article.id, lieuId);
    const disponible = dispo / (l.conditionnement?.coefficient ?? 1);
    return Math.max(0, Math.min(quantite, disponible));
  }

  /** Stock physique du lieu (reserve compris) : ce qu'on peut emporter apres confirmation. */
  stockAuLieu(articleId: number, lieuId: number): number {
    return Math.max(0, this.disponibilites().find((d) => d.articleId === articleId && d.lieuId === lieuId)?.stock ?? 0);
  }

  dispoAuLieu(articleId: number, lieuId: number): number {
    return this.disponibilites().find((d) => d.articleId === articleId && d.lieuId === lieuId)?.disponible ?? 0;
  }

  /** Nombre de produits que le lieu peut servir en entier, pour guider le choix global. */
  produitsServis(lieuId: number): number {
    return this.lignes().filter((l) => this.dispoAuLieu(l.article.id, lieuId) >= unitesDeBase(l)).length;
  }

  /** Un seul geste pour tout le panier ; chaque ligne reste modifiable ensuite. */
  appliquerLieuATous(lieuId: number | null): void {
    if (lieuId === null) {
      return;
    }
    for (const l of this.lignes()) {
      this.changerLieuLigne(l, lieuId);
    }
  }

  /** Toute la ligne dans un seul lieu (la repartition eventuelle est abandonnee). */
  changerLieuLigne(l: LignePanier, lieuId: number): void {
    this.parts.update((v) => ({ ...v, [this.panier.cleLigne(l)]: [{ lieuId, quantite: l.quantite, emporte: 0 }] }));
    this.changerLieuPart(l, 0, lieuId);
  }

  /** Ce qui part avec le bon de retrait, dans l'unite du stock. */
  resteBaseLieux(l: LignePanier): number {
    return arrondi(enBase(l, l.quantite) - this.partsDe(l).reduce((s, p) => s + enBase(l, p.emporte), 0));
  }
}
