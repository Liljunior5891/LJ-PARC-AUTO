import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Location } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { ExamenEleve, LIBELLES_TYPE_EXAMEN, PeriodeEleve } from '../../core/models/examen';
import { telecharger } from '../../core/services/examen.service';
import { EspaceEleveService } from '../../core/services/espace-eleve.service';

/** Examen ouvert par le code QR de la salle, garde le temps de la connexion. */
const CLE_ENTREE = 'nova.eleve.entree';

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
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);

  readonly examens = signal<ExamenEleve[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly hors = signal(!navigator.onLine);
  readonly aCommencer = signal<ExamenEleve | null>(null);
  readonly enCours = signal(false);
  readonly libellesType = LIBELLES_TYPE_EXAMEN;
  code = '';
  codeSalle = '';
  mdp = { actuel: '', nouveau: '', confirmation: '' };
  readonly erreurMdp = signal<string | null>(null);
  readonly periodes = signal<PeriodeEleve[]>([]);

  readonly disponibles = computed(() => this.examens().filter((e) => ['DISPONIBLE', 'EN_COURS', 'VERROUILLEE'].includes(e.etat)));
  readonly aVenir = computed(() => this.examens().filter((e) => e.etat === 'A_VENIR'));
  readonly passes = computed(() => this.examens().filter((e) => e.etat === 'REMISE' || e.etat === 'MANQUE'));
  /** Copies commencees sur cet appareil et pas encore envoyees : a reprendre en priorite. */
  readonly copiesLocales = signal<number[]>([]);

  ngOnInit(): void {
    // Code QR de la salle scanne avec le telephone : garde le temps de la connexion si besoin.
    const examenId = this.route.snapshot.paramMap.get('examenId');
    if (examenId) {
      sessionStorage.setItem(CLE_ENTREE, JSON.stringify({ examenId: Number(examenId), code: this.route.snapshot.paramMap.get('code') ?? '' }));
      this.location.replaceState('/eleve/examens');
    }
    if (!this.service.jeton) {
      this.router.navigate(['/eleve'], { replaceUrl: true });
      return;
    }
    this.copiesLocales.set(this.service.copiesEnCours());
    this.service.moi().subscribe({ error: (e) => this.gererErreur(e) });
    this.charger();
  }

  charger(): void {
    this.service.bulletins().subscribe({ next: (p) => this.periodes.set(p.filter((x) => x.notes)), error: () => this.periodes.set([]) });
    this.service.examens().subscribe({
      next: (l) => {
        this.examens.set(l);
        this.entreeEnAttente(l);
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
    this.codeSalle = '';
    this.erreur.set(null);
    this.aCommencer.set(e);
  }

  /** Apres le scan du QR de la salle : ouvre l'examen avec le code deja rempli. */
  private entreeEnAttente(liste: ExamenEleve[]): void {
    let entree: { examenId: number; code: string } | null = null;
    try {
      entree = JSON.parse(sessionStorage.getItem(CLE_ENTREE) ?? 'null');
    } catch {
      entree = null;
    }
    sessionStorage.removeItem(CLE_ENTREE);
    const e = entree ? liste.find((x) => x.id === entree!.examenId) : undefined;
    if (!e || !['DISPONIBLE', 'EN_COURS', 'VERROUILLEE'].includes(e.etat)) {
      if (entree) {
        this.erreur.set('Cet examen n\'est pas disponible pour vous en ce moment.');
      }
      return;
    }
    this.ouvrir(e);
    this.codeSalle = entree!.code;
  }

  codeSalleValide(): boolean {
    return /^\d{6}$/.test(this.codeSalle.replace(/\s/g, ''));
  }

  bulletin(p: PeriodeEleve): void {
    this.service.bulletinPdf(p.id).subscribe({
      next: (b) => telecharger(b, `bulletin-${p.libelle}.pdf`.replace(/\s+/g, '-')),
      error: () => this.erreur.set('Bulletin indisponible pour le moment.')
    });
  }

  certificat(e: ExamenEleve): void {
    if (!e.copieId) {
      return;
    }
    this.service.certificatPdf(e.copieId).subscribe({
      next: (b) => telecharger(b, `certificat-${e.titre}.pdf`.replace(/\s+/g, '-')),
      error: () => this.erreur.set('Certificat indisponible pour le moment.')
    });
  }

  voirResultat(e: ExamenEleve): void {
    if (e.copieId) {
      this.router.navigate(['/eleve/resultats', e.copieId]);
    }
  }

  commencer(): void {
    const e = this.aCommencer();
    if (!e || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.service.commencer(e.id, e.codeRequis ? this.code.trim() : null, e.entreeSalle ? this.codeSalle.replace(/\s/g, '') : null).subscribe({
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
