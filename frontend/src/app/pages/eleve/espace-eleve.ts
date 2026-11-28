import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ExamenEleve, LIBELLES_TYPE_EXAMEN } from '../../core/models/examen';
import { EspaceEleveService } from '../../core/services/espace-eleve.service';

/**
 * Examens de l'eleve : a venir, disponibles (code d'acces si besoin), en
 * cours, remis, et notes une fois publiees. Mot de passe a changer a la
 * premiere connexion.
 */
@Component({
  selector: 'app-espace-eleve',
  imports: [FormsModule, DatePipe],
  templateUrl: './espace-eleve.html',
  styleUrls: ['./_eleve.scss', './espace-eleve.scss']
})
export class EspaceEleve implements OnInit {
  readonly service = inject(EspaceEleveService);
  private readonly router = inject(Router);

  readonly examens = signal<ExamenEleve[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly hors = signal(!navigator.onLine);
  readonly aCommencer = signal<ExamenEleve | null>(null);
  readonly enCours = signal(false);
  readonly libellesType = LIBELLES_TYPE_EXAMEN;
  code = '';
  mdp = { actuel: '', nouveau: '', confirmation: '' };
  readonly erreurMdp = signal<string | null>(null);

  readonly disponibles = computed(() => this.examens().filter((e) => ['DISPONIBLE', 'EN_COURS', 'VERROUILLEE'].includes(e.etat)));
  readonly aVenir = computed(() => this.examens().filter((e) => e.etat === 'A_VENIR'));
  readonly passes = computed(() => this.examens().filter((e) => e.etat === 'REMISE' || e.etat === 'MANQUE'));
  /** Copies commencees sur cet appareil et pas encore envoyees : a reprendre en priorite. */
  readonly copiesLocales = signal<number[]>([]);

  ngOnInit(): void {
    if (!this.service.jeton) {
      this.router.navigate(['/eleve'], { replaceUrl: true });
      return;
    }
    this.copiesLocales.set(this.service.copiesEnCours());
    this.service.moi().subscribe({ error: (e) => this.gererErreur(e) });
    this.charger();
  }

  charger(): void {
    this.service.examens().subscribe({
      next: (l) => {
        this.examens.set(l);
        this.hors.set(false);
      },
      error: (e) => this.gererErreur(e)
    });
  }

  reprendre(copieId: number): void {
    this.router.navigate(['/eleve/passation', copieId]);
  }

  ouvrir(e: ExamenEleve): void {
    if (e.copieId && (e.etat === 'EN_COURS' || e.etat === 'VERROUILLEE')) {
      this.router.navigate(['/eleve/passation', e.copieId]);
      return;
    }
    this.code = '';
    this.erreur.set(null);
    this.aCommencer.set(e);
  }

  commencer(): void {
    const e = this.aCommencer();
    if (!e || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.service.commencer(e.id, e.codeRequis ? this.code.trim() : null).subscribe({
      next: (p) => {
        this.enCours.set(false);
        this.service.ecrireCopie({
          passation: p, decalage: new Date(p.maintenant).getTime() - Date.now(),
          reponses: Object.fromEntries(p.reponses.map((r) => [String(r.questionId), { valeur: r.valeur, reponduLe: r.reponduLe ?? p.maintenant, envoyee: true }])),
          incidents: [], sorties: p.sorties, position: 0, tempsQuestions: {}, questionsCloses: [], verrouillee: p.statut === 'VERROUILLEE',
          remise: null, entree: false
        });
        this.router.navigate(['/eleve/passation', p.copieId]);
      },
      error: (err) => {
        this.enCours.set(false);
        this.erreur.set(err?.error?.message ?? 'Impossible de commencer.');
      }
    });
  }

  changerMotDePasse(): void {
    if (this.mdp.nouveau !== this.mdp.confirmation) {
      this.erreurMdp.set('Les deux mots de passe ne sont pas identiques.');
      return;
    }
    this.service.changerMotDePasse(this.mdp.actuel, this.mdp.nouveau).subscribe({
      next: () => {
        this.mdp = { actuel: '', nouveau: '', confirmation: '' };
        this.erreurMdp.set(null);
      },
      error: (e) => this.erreurMdp.set(e?.error?.message ?? 'Changement impossible.')
    });
  }

  deconnecter(): void {
    this.service.deconnecter();
    this.router.navigate(['/eleve']);
  }

  libelleEtat(e: ExamenEleve): string {
    return ({ A_VENIR: 'A venir', DISPONIBLE: 'Disponible', EN_COURS: 'En cours', VERROUILLEE: 'Bloquee', REMISE: 'Remise',
      MANQUE: 'Non passe' } as Record<string, string>)[e.etat] ?? e.etat;
  }

  private gererErreur(e: { status?: number; error?: { message?: string } }): void {
    if (e?.status === 401) {
      this.service.oublierSession();
      this.router.navigate(['/eleve'], { replaceUrl: true });
    } else if (e?.status === 0) {
      this.hors.set(true);
    } else {
      this.erreur.set(e?.error?.message ?? 'Chargement impossible.');
    }
  }
}
