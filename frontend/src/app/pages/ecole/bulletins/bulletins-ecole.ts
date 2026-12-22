import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { BulletinEcole, SyntheseBulletins, libelleDecision } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { imprimerBulletinsEcole } from '../../../shared/documents-ecole';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Resultats de la classe sur la periode : rangs, bulletins imprimes, publication aux parents, decisions de fin d'annee. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-bulletins-ecole',
  imports: [IconeTrait, FormsModule, DecimalPipe, Modale, ChoixEcole],
  templateUrl: './bulletins-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class BulletinsEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly admin = inject(AuthService).aRole('ADMIN');
  readonly libelleDecision = libelleDecision;

  readonly synthese = signal<SyntheseBulletins | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly derniere = computed(() => {
    const p = this.ctx.periodes();
    return p.length > 0 && p[p.length - 1].id === this.ctx.periodeId();
  });

  readonly detail = signal<BulletinEcole | null>(null);
  appreciation = '';
  readonly decisions = signal<Record<number, string>>({});
  readonly decisionsOuvertes = signal(false);
  private readonly seuil = signal(10);

  constructor() {
    this.service.reglages().subscribe((r) => this.seuil.set(r.seuilPassage));
  }

  charger(): void {
    const c = this.ctx.classeId(), p = this.ctx.periodeId();
    this.succes.set(null);
    if (!c || !p) {
      this.synthese.set(null);
      return;
    }
    this.service.bulletins(c, p).subscribe({
      next: (s) => this.synthese.set(s),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  imprimerTout(): void {
    const s = this.synthese();
    if (s) {
      imprimerBulletinsEcole([...s.bulletins].sort((a, b) => a.eleve.localeCompare(b.eleve)));
    }
  }

  ouvrir(b: BulletinEcole): void {
    this.detail.set(b);
    this.appreciation = b.appreciationConseil ?? '';
  }

  enregistrerAppreciation(): void {
    const b = this.detail();
    if (!b) {
      return;
    }
    this.service.apprecier(this.ctx.classeId()!, { eleveId: b.eleveId, periodeId: this.ctx.periodeId()!, matiereId: null, texte: this.appreciation }).subscribe({
      next: () => {
        this.detail.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  publier(): void {
    const s = this.synthese();
    if (!s || !window.confirm(`Publier les bulletins du ${s.periode} de la ${s.classe} ? Les parents les verront et seront prévenus par WhatsApp.`)) {
      return;
    }
    this.enCours.set(true);
    this.service.publier(s.classeId, s.periodeId).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.charger();
        this.succes.set(`Bulletins publiés. ${r.prevenus} parent(s) prévenu(s) par WhatsApp.`);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Publication impossible.');
      }
    });
  }

  retirer(): void {
    const s = this.synthese();
    if (s) {
      this.service.retirerPublication(s.classeId, s.periodeId).subscribe(() => this.charger());
    }
  }

  ouvrirDecisions(): void {
    const s = this.synthese();
    if (!s) {
      return;
    }
    const seuil = this.seuil();
    const d: Record<number, string> = {};
    // Proposition : admis si la moyenne annuelle (ou de la periode) atteint 10, sinon redouble ; deja decide : garde.
    s.bulletins.forEach((b) => {
      const m = b.moyenneAnnuelle ?? b.moyenne;
      d[b.eleveId] = b.decision ?? (s.universite ? (b.semestre?.valide ? 'ADMIS' : 'REDOUBLE') : m == null ? '' : m >= seuil ? 'ADMIS' : 'REDOUBLE');
    });
    this.decisions.set(d);
    this.decisionsOuvertes.set(true);
  }

  changerDecision(eleveId: number, v: string): void {
    this.decisions.update((d) => ({ ...d, [eleveId]: v }));
  }

  enregistrerDecisions(): void {
    const d = this.decisions();
    this.service.decider(this.ctx.classeId()!, Object.entries(d).map(([k, v]) => ({ eleveId: Number(k), decision: v || null }))).subscribe({
      next: () => {
        this.decisionsOuvertes.set(false);
        this.charger();
        this.succes.set('Décisions du conseil enregistrées.');
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
