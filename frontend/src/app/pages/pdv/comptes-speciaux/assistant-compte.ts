import { Injectable, inject, signal } from '@angular/core';
import { ApercuCompte } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { FinanceursCompte, LigneFinanceur } from './financeurs-compte';
import { ProduitsCompte } from './produits-compte';
import { SuiviComptes } from './suivi-comptes';

interface SaisieAssistant {
  articles: { id: number; libelle: string }[];
  categories: { id: number; libelle: string }[];
  nom: string;
  nomTouche: boolean;
  lignes: LigneFinanceur[];
  marges: boolean;
  margeDifferente: boolean;
  repartir: boolean;
  /** Part du stock de chaque financeur ; cle 'E' = l'entreprise. */
  montants: Record<string, number | null>;
  montantsTouches: boolean;
}

/** Creation d'un compte en une fois : produits, financeurs et repartition du stock deja en magasin. */
@Injectable()
export class AssistantCompte {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly financeurs = inject(FinanceursCompte);
  private readonly produits = inject(ProduitsCompte);
  private readonly suivi = inject(SuiviComptes);

  readonly saisieAssistant = signal<SaisieAssistant | null>(null);
  readonly apercu = signal<ApercuCompte | null>(null);

  nouveauCompte(): void {
    this.suivi.erreurSaisie.set(null);
    this.apercu.set(null);
    this.service.formulaire(null).subscribe({
      next: (f) => {
        this.produits.formulaire.set(f);
        this.saisieAssistant.set({ articles: [], categories: [], nom: '', nomTouche: false,
          lignes: [{ associeId: null, taux: null, tauxMarge: null }], marges: true, margeDifferente: false,
          repartir: false, montants: {}, montantsTouches: false });
      },
      error: (e) => this.suivi.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  assistantCategorie(s: SaisieAssistant, id: number | null): void {
    this.produits.ajouterCategorie(s, id);
    this.actualiserApercu(s);
  }

  assistantArticle(s: SaisieAssistant, id: number | null): void {
    this.produits.ajouterArticle(s, id);
    this.actualiserApercu(s);
  }

  assistantRetirerCategorie(s: SaisieAssistant, id: number): void {
    this.produits.retirerCategorie(s, id);
    this.actualiserApercu(s);
  }

  assistantRetirerArticle(s: SaisieAssistant, id: number): void {
    this.produits.retirerArticle(s, id);
    this.actualiserApercu(s);
  }

  /** Nom propose et stock au cout des produits choisis ; la repartition suit. */
  private actualiserApercu(s: SaisieAssistant): void {
    if (!s.articles.length && !s.categories.length) {
      this.apercu.set(null);
      this.saisieAssistant.set({ ...s });
      return;
    }
    this.service.apercu(s.articles.map((a) => a.id), s.categories.map((c) => c.id)).subscribe({
      next: (a) => {
        this.apercu.set(a);
        const courante = this.saisieAssistant();
        if (!courante) {
          return;
        }
        if (!courante.nomTouche) {
          courante.nom = a.nomPropose;
        }
        this.repartirSiAuto(courante);
      },
      error: (e) => this.suivi.erreurSaisie.set(e?.error?.message ?? 'Calcul du stock impossible.')
    });
  }

  changerLignesAssistant(s: SaisieAssistant): void {
    this.repartirSiAuto(s);
  }

  ajouterLigneAssistant(s: SaisieAssistant): void {
    s.lignes = [...s.lignes, { associeId: null, taux: null, tauxMarge: null }];
    this.repartirSiAuto(s);
  }

  retirerLigneAssistant(s: SaisieAssistant, index: number): void {
    s.lignes = s.lignes.filter((_, i) => i !== index);
    this.repartirSiAuto(s);
  }

  private repartirSiAuto(s: SaisieAssistant): void {
    if (!s.montantsTouches) {
      this.repartir(s);
    }
    this.saisieAssistant.set({ ...s });
  }

  /** Le stock en magasin reparti selon les taux ; l'entreprise prend le reste (arrondi compris). */
  repartirSelonTaux(s: SaisieAssistant): void {
    s.montantsTouches = false;
    this.repartirSiAuto(s);
  }

  private repartir(s: SaisieAssistant): void {
    const valeur = this.apercu()?.valeurStock ?? 0;
    const montants: Record<string, number | null> = {};
    let total = 0;
    for (const l of s.lignes) {
      if (l.associeId !== null && Number(l.taux) > 0) {
        const m = Math.round(valeur * Number(l.taux) / 100);
        montants[`${l.associeId}`] = m;
        total += m;
      }
    }
    montants['E'] = Math.max(0, Math.round(valeur - total));
    s.montants = montants;
  }

  toucherMontants(s: SaisieAssistant): void {
    s.montantsTouches = true;
  }

  /** Lignes de la repartition du stock : les financeurs choisis puis l'entreprise. */
  partsStock(s: SaisieAssistant): { cle: string; nom: string }[] {
    const lignes = s.lignes.filter((l) => l.associeId !== null)
      .map((l) => ({ cle: `${l.associeId}`, nom: this.nomAssocie(l.associeId!) }));
    return [...lignes, { cle: 'E', nom: 'Entreprise' }];
  }

  totalMontants(s: SaisieAssistant): number {
    return Object.values(s.montants).reduce<number>((t, m) => t + (Number(m) || 0), 0);
  }

  nomAssocie(id: number): string {
    return this.produits.formulaire()?.associes.find((a) => a.id === id)?.libelle ?? 'Associe';
  }

  creerAssistant(): void {
    const s = this.saisieAssistant();
    if (!s || this.suivi.envoi()) {
      return;
    }
    if (!s.articles.length && !s.categories.length) {
      this.suivi.erreurSaisie.set('Choisissez au moins une categorie ou un produit.');
      return;
    }
    const lignes = s.lignes.filter((l) => l.associeId !== null || l.taux !== null);
    if (!lignes.length || lignes.some((l) => l.associeId === null || !(Number(l.taux) > 0))) {
      this.suivi.erreurSaisie.set('Indiquez au moins un financeur, chacun avec son taux de financement.');
      return;
    }
    if (new Set(lignes.map((l) => l.associeId)).size !== lignes.length) {
      this.suivi.erreurSaisie.set('Un associe figure deux fois.');
      return;
    }
    if (this.financeurs.tauxRestant(lignes) < 0) {
      this.suivi.erreurSaisie.set('Les taux de financement depassent 100 %.');
      return;
    }
    if (s.marges && !this.financeurs.margesValides(lignes, s.margeDifferente)) {
      this.suivi.erreurSaisie.set('Les parts de marge depassent 100 %.');
      return;
    }
    const apportsStock = s.repartir
      ? Object.entries(s.montants).filter(([, m]) => Number(m) > 0)
        .map(([cle, m]) => ({ associeId: cle === 'E' ? null : Number(cle), montant: Number(m) }))
      : [];
    this.suivi.envoi.set(true);
    this.service.assistant({
      nom: s.nom.trim() || null,
      articleIds: s.articles.map((a) => a.id),
      categorieIds: s.categories.map((c) => c.id),
      financeurs: lignes.map((l) => ({ associeId: l.associeId!, tauxFinancement: Number(l.taux),
        tauxMarge: this.financeurs.marge(l, s.margeDifferente) })),
      marges: s.marges,
      apportsStock
    }).subscribe({
      next: (d) => {
        this.suivi.envoi.set(false);
        this.saisieAssistant.set(null);
        this.suivi.detail.set(d);
        this.suivi.succes.set(`Compte ${d.compte.nom} cree` + (s.marges ? ', avec les parts de marge des financeurs.' : '.'));
        this.suivi.charger();
      },
      error: (e) => this.suivi.echec(e)
    });
  }
}
