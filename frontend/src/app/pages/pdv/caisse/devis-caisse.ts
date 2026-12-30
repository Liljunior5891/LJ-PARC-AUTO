import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, map, of } from 'rxjs';
import { Devis, DevisRequete } from '../../../core/models/materiaux';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { francs } from '../../../shared/montant';
import { AvisCaisse } from './avis-caisse';
import { CatalogueCaisse } from './catalogue-caisse';
import { ClientCaisse } from './client-caisse';
import { LignePanier, remiseDe } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';

/** Les devis a la caisse : enregistrer le panier en devis, en reprendre un dans le panier. */
@Injectable()
export class DevisCaisse {
  private readonly service = inject(MateriauxService);
  private readonly panier = inject(PanierCaisse);
  private readonly client = inject(ClientCaisse);
  private readonly catalogue = inject(CatalogueCaisse);
  private readonly avis = inject(AvisCaisse);

  /** Devis repris dans le panier : l'encaissement le reglera. */
  readonly charge = signal<Devis | null>(null);
  readonly enregistrement = signal(false);
  private note = '';

  // Fenetre des devis en cours
  readonly fenetre = signal(false);
  readonly ouverts = signal<Devis[]>([]);
  /** Recherche par numero, client ou telephone. */
  readonly recherche = signal('');
  readonly filtres = computed(() => {
    const motif = this.recherche().trim().toLowerCase();
    return !motif ? this.ouverts() : this.ouverts().filter((d) =>
      [d.numero, d.clientNom, d.clientTelephone ?? ''].some((t) => t.toLowerCase().includes(motif)));
  });
  readonly totalFiltres = computed(() => this.filtres().reduce((s, d) => s + d.total, 0));

  ouvrirFenetre(): void {
    this.recherche.set('');
    this.fenetre.set(true);
    this.service.devis({ statut: 'EN_COURS' }).subscribe({
      next: (p) => this.ouverts.set(p.content),
      error: () => this.ouverts.set([])
    });
  }

  /** Charge un devis dans le panier, a ses prix : il se modifie ou s'encaisse. */
  charger(resume: Devis, pret: () => void): void {
    const appliquer = (d: Devis) => {
      const lignes = this.lignesDe(d);
      if (!lignes) {
        return;
      }
      this.panier.lignes.set(lignes);
      this.panier.remise.set(d.remise);
      this.panier.modifie.set(false);
      this.note = d.note ?? '';
      this.client.reprendre(d.clientNom, d.clientId);
      this.charge.set(d);
      this.fenetre.set(false);
      pret();
      if (d.expire) {
        this.avis.signaler(`Le devis ${d.numero} a expire : un gerant doit le prolonger avant l'encaissement.`);
      }
    };
    if (resume.lignes?.length) {
      appliquer(resume);
    } else {
      this.service.unDevis(resume.id).subscribe({ next: appliquer });
    }
  }

  /** Devis demande par l'adresse de la page : il attend la lecture du catalogue (ses lignes renvoient aux produits). */
  chargerParId(id: number, pret: () => void): void {
    const quandPret = (d: Devis, essais = 0): void => {
      if (this.catalogue.articles().length === 0 && essais < 20) {
        setTimeout(() => quandPret(d, essais + 1), 250);
        return;
      }
      this.charger(d, pret);
    };
    this.service.unDevis(id).subscribe({
      next: (d) => quandPret(d),
      error: (e) => this.avis.signaler(this.avis.message(e, 'Devis introuvable.'))
    });
  }

  /** Enregistre le panier en devis (ou met a jour le devis charge) et propose son impression. */
  enregistrer(): void {
    if (this.panier.lignes().length === 0 || this.enregistrement()) {
      return;
    }
    const refusee = this.panier.lignes().find((l) => this.panier.remiseRefusee(l));
    if (refusee) {
      this.avis.signaler(`La remise sur ${refusee.article.nom} depasse son prix : corrigez-la avant d'enregistrer le devis.`);
      return;
    }
    if (!this.client.fiche() && !this.client.nom.trim()) {
      this.avis.signaler('Indiquez le client du devis (fiche ou nom).');
      return;
    }
    this.enregistrement.set(true);
    const devis = this.charge();
    const requete = this.requete();
    (devis ? this.service.modifierDevis(devis.id, requete) : this.service.creerDevis(requete)).subscribe({
      next: (enregistre) => {
        this.enregistrement.set(false);
        this.service.devisPdf(enregistre.id).subscribe({ next: (pdf) => this.service.ouvrirPdf(pdf) });
        this.quitter();
        this.avis.signaler(`Devis ${enregistre.numero} enregistre (${enregistre.total.toLocaleString('fr-FR')} F), valable jusqu'au `
          + `${new Date(enregistre.valableJusqu).toLocaleDateString('fr-FR')}.`);
      },
      error: (e) => {
        this.enregistrement.set(false);
        this.avis.signaler(this.avis.message(e, 'Enregistrement du devis impossible.'));
      }
    });
  }

  /** Enregistre les changements du panier dans le devis charge, s'il y en a ; rend le devis a encaisser. */
  mettreAJour(devis: Devis): Observable<Devis> {
    if (!this.panier.modifie()) {
      return of(devis);
    }
    return this.service.modifierDevis(devis.id, this.requete()).pipe(map((maj) => {
      this.charge.set(maj);
      this.panier.modifie.set(false);
      return maj;
    }));
  }

  /** Oublie le devis charge et vide le panier, sans rien modifier au devis. */
  quitter(): void {
    this.panier.vider();
    this.client.oublier();
    this.charge.set(null);
    this.note = '';
  }

  /** Lignes du panier aux prix garantis par le devis ; null si un produit n'est plus vendu. */
  private lignesDe(d: Devis): LignePanier[] | null {
    const lignes: LignePanier[] = [];
    for (const l of d.lignes) {
      const article = this.catalogue.article(l.articleId);
      if (!article) {
        this.avis.signaler(`${l.libelle} n'est plus en vente : refaites le devis.`);
        return null;
      }
      const conditionnement = l.conditionnementId
        ? this.catalogue.conditionnementsDe(article).find((c) => c.id === l.conditionnementId) ?? null
        : null;
      if (l.conditionnementId && !conditionnement) {
        this.avis.signaler(`Le conditionnement de ${l.libelle} n'est plus vendu : refaites le devis.`);
        return null;
      }
      lignes.push({
        article: conditionnement ? article : { ...article, prixVente: l.prixUnitaire },
        conditionnement: conditionnement ? { ...conditionnement, prixVente: l.prixUnitaire } : null,
        quantite: l.quantite,
        remise: l.remise > 0 ? { valeur: l.remise, pourcent: false } : undefined
      });
    }
    return lignes;
  }

  private requete(): DevisRequete {
    const fiche = this.client.fiche();
    return {
      clientId: fiche?.id ?? null,
      clientNom: fiche ? null : this.client.nom.trim() || null,
      lignes: this.panier.lignes().map((l) => ({
        articleId: l.article.id,
        conditionnementId: l.conditionnement?.id ?? null,
        quantite: l.quantite,
        remise: remiseDe(l)
      })),
      remise: francs(this.panier.remise() || 0),
      valableJusqu: this.charge()?.valableJusqu ?? null,
      note: this.note.trim() || null
    };
  }
}
