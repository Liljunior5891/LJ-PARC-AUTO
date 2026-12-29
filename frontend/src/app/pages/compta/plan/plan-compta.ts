import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { AffectationCompte, CompteComptable, ReglagesCompta } from '../../../core/models/compta';
import { ComptaService } from '../../../core/services/compta.service';
import { Modale } from '../../../shared/modale';
import { aujourdhui } from '../../../shared/periode';

/** Plan comptable SYSCOHADA, compte de charge de chaque categorie de depense, et reglages (debut, TVA). */
@Component({
  selector: 'app-plan-compta',
  imports: [FormsModule, Modale],
  templateUrl: './plan-compta.html',
  styleUrl: '../_compta.scss'
})
export class PlanCompta implements OnInit {
  private readonly service = inject(ComptaService);
  private readonly auth = inject(AuthService);

  readonly aujourdhui = aujourdhui();
  readonly admin = this.auth.aRole('ADMIN');
  readonly onglet = signal<'plan' | 'categories' | 'reglages'>('plan');
  readonly comptes = signal<CompteComptable[]>([]);
  readonly affectations = signal<AffectationCompte[]>([]);
  readonly reglages = signal<ReglagesCompta | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly recherche = signal('');
  readonly fiche = signal<CompteComptable | null>(null);
  readonly formulaireOuvert = signal(false);
  formulaire = { numero: '', libelle: '', actif: true };

  readonly filtres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return q ? this.comptes().filter((c) => c.numero.startsWith(q) || c.libelle.toLowerCase().includes(q)) : this.comptes();
  });
  readonly charges = computed(() => this.comptes().filter((c) => c.numero.startsWith('6') && c.actif));

  ngOnInit(): void {
    this.chargerPlan();
    this.service.reglages().subscribe({ next: (r) => this.reglages.set(r) });
  }

  choisir(o: 'plan' | 'categories' | 'reglages'): void {
    this.onglet.set(o);
    this.succes.set(null);
    if (o === 'categories') {
      this.service.affectations().subscribe({ next: (a) => this.affectations.set(a), error: () => this.erreur.set('Chargement impossible.') });
    }
  }

  chargerPlan(): void {
    this.service.plan().subscribe({ next: (c) => this.comptes.set(c), error: () => this.erreur.set('Chargement du plan impossible.') });
  }

  nouveau(): void {
    this.fiche.set(null);
    this.formulaire = { numero: '', libelle: '', actif: true };
    this.erreurFormulaire.set(null);
    this.formulaireOuvert.set(true);
  }

  modifier(c: CompteComptable): void {
    this.fiche.set(c);
    this.formulaire = { numero: c.numero, libelle: c.libelle, actif: c.actif };
    this.erreurFormulaire.set(null);
    this.formulaireOuvert.set(true);
  }

  enregistrer(): void {
    const c = this.fiche();
    const appel = c ? this.service.modifierCompte(c.id, this.formulaire) : this.service.creerCompte(this.formulaire);
    appel.subscribe({
      next: () => {
        this.formulaireOuvert.set(false);
        this.chargerPlan();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  affecter(a: AffectationCompte, compte: string): void {
    this.service.affecter(a.cle, compte).subscribe({
      next: () => this.succes.set(`${a.categorie} : compte ${compte}.`),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  enregistrerReglages(): void {
    const r = this.reglages();
    if (!r) {
      return;
    }
    this.service.modifierReglages(r).subscribe({
      next: (x) => {
        this.reglages.set(x);
        this.succes.set('Réglages enregistrés.');
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
