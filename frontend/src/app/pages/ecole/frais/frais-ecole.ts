import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Frais } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Frais de l'annee : pour toutes les classes ou une seule, avec leur echeance. */
@Component({
  selector: 'app-frais-ecole',
  imports: [FormsModule, DecimalPipe, DatePipe, Modale, ChampMontant, ChoixEcole],
  templateUrl: './frais-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class FraisEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly admin = inject(AuthService).aRole('ADMIN');
  readonly liste = signal<Frais[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly fiche = signal<Frais | null>(null);
  readonly ouvert = signal(false);
  readonly erreurFormulaire = signal<string | null>(null);
  formulaire = this.vide();

  /** Total d'une annee par classe : frais communs + frais de la classe (hors frais des nouveaux). */
  readonly parClasse = computed(() => this.ctx.classes().map((c) => {
    const l = this.liste().filter((f) => f.actif && (f.classeId == null || f.classeId === c.id));
    return { classe: c.nom, ancien: l.filter((f) => !f.nouveauxSeulement).reduce((s, f) => s + f.montant, 0),
      nouveau: l.reduce((s, f) => s + f.montant, 0) };
  }));

  charger(): void {
    const annee = this.ctx.anneeId();
    if (!annee) {
      this.liste.set([]);
      return;
    }
    this.service.frais(annee).subscribe({ next: (l) => this.liste.set(l), error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.') });
  }

  private vide() {
    return { libelle: '', classeId: null as number | null, montant: null as number | null, echeance: '', nouveauxSeulement: false, ordre: 0, actif: true };
  }

  ouvrir(f: Frais | null): void {
    this.fiche.set(f);
    this.erreurFormulaire.set(null);
    this.formulaire = f ? { libelle: f.libelle, classeId: f.classeId, montant: f.montant, echeance: f.echeance ?? '', nouveauxSeulement: f.nouveauxSeulement,
      ordre: f.ordre, actif: f.actif } : { ...this.vide(), ordre: this.liste().length + 1 };
    this.ouvert.set(true);
  }

  enregistrer(): void {
    const f = this.formulaire;
    this.service.enregistrerFrais(this.fiche()?.id ?? null, { anneeId: this.ctx.anneeId()!, classeId: f.classeId, libelle: f.libelle, montant: f.montant ?? 0,
      echeance: f.echeance || null, nouveauxSeulement: f.nouveauxSeulement, ordre: f.ordre, actif: f.actif }).subscribe({
      next: () => {
        this.ouvert.set(false);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
