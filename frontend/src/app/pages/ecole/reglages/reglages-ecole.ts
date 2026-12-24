import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ReglagesEcole, Ue } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Calcul des moyennes, messages aux parents et, a l'universite, unites d'enseignement et credits. */
@Component({
  selector: 'app-reglages-ecole',
  imports: [FormsModule, Modale, ChoixEcole],
  templateUrl: './reglages-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class ReglagesEcolePage implements OnInit {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly reglages = signal<ReglagesEcole | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  form: ReglagesEcole = { poidsClasse: 1, poidsComposition: 1, seuilPassage: 10, notifierAbsences: true, notifierBulletins: true, notifierPaiements: true,
    heureEntree: '07:30', toleranceMinutes: 5, notifierPointages: false, paiementEnLigne: false, preinscriptionEnLigne: false, signataire: '', ville: '' };
  readonly universite = computed(() => this.reglages()?.variante === 'UNIVERSITE');

  readonly ues = signal<Ue[]>([]);
  readonly ouvert = signal(false);
  readonly fiche = signal<Ue | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  ue = this.vide();

  ngOnInit(): void {
    this.service.reglages().subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.form = { ...r };
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  enregistrer(): void {
    this.service.modifierReglages(this.form).subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.succes.set('Réglages enregistrés.');
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  chargerUes(): void {
    const c = this.ctx.classeId();
    if (this.universite() && c) {
      this.service.ues(c).subscribe((l) => this.ues.set(l));
    }
  }

  private vide() {
    return { periodeOrdre: 1, code: '', nom: '', credits: 6, matiereIds: [] as number[] };
  }

  ouvrir(u: Ue | null): void {
    this.fiche.set(u);
    this.erreurFormulaire.set(null);
    this.ue = u ? { periodeOrdre: u.periodeOrdre, code: u.code, nom: u.nom, credits: u.credits, matiereIds: [...u.matiereIds] } : this.vide();
    this.ouvert.set(true);
  }

  basculer(id: number): void {
    this.ue.matiereIds = this.ue.matiereIds.includes(id) ? this.ue.matiereIds.filter((m) => m !== id) : [...this.ue.matiereIds, id];
  }

  enregistrerUe(): void {
    this.service.enregistrerUe(this.fiche()?.id ?? null, { classeId: this.ctx.classeId(), ...this.ue }).subscribe({
      next: () => {
        this.ouvert.set(false);
        this.chargerUes();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimerUe(): void {
    const u = this.fiche();
    if (u && window.confirm(`Supprimer l'UE ${u.code} ?`)) {
      this.service.supprimerUe(u.id).subscribe(() => {
        this.ouvert.set(false);
        this.chargerUes();
      });
    }
  }
}
