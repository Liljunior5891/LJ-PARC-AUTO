import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DecisionPassage, PassageClasse } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { IconeTrait } from '../../../shared/icone-trait';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

type Choix = Record<number, { decision: DecisionPassage | null; classeId: number | null }>;

/** Passages et reinscriptions d'une classe, et creation de l'annee suivante. */
@Component({
  selector: 'app-fin-annee-ecole',
  imports: [FormsModule, DecimalPipe, IconeTrait, Modale, ChoixEcole],
  templateUrl: './fin-annee-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class FinAnneeEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly passage = signal<PassageClasse | null>(null);
  readonly choix = signal<Choix>({});
  readonly versAdmis = signal<number | null>(null);
  readonly versRedouble = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);

  readonly anneeOuverte = signal(false);
  readonly erreurFormulaire = signal<string | null>(null);
  annee = { libelle: '', debut: '', fin: '', copierFrais: true };

  readonly reinscrits = computed(() => (this.passage()?.lignes ?? []).filter((l) => l.prochaineClasse).length);
  /** Eleves decides, sauf ceux qui sont deja reinscrits. */
  readonly aEnvoyer = computed(() => (this.passage()?.lignes ?? []).filter((l) => !l.prochaineClasse && this.choix()[l.eleveId]?.decision)
    .map((l) => ({ eleveId: l.eleveId, ...this.choix()[l.eleveId] })));
  readonly aReinscrire = computed(() => this.aEnvoyer().filter((l) => l.classeId && l.decision !== 'EXCLU').length);

  charger(): void {
    this.succes.set(null);
    this.relire();
  }

  private relire(): void {
    const classe = this.ctx.classeId();
    this.erreur.set(null);
    this.passage.set(null);
    if (!classe) {
      return;
    }
    this.service.passage(classe).subscribe({
      next: (p) => {
        if (classe !== this.ctx.classeId()) {
          return;
        }
        // Les redoublants reprennent la classe du meme nom ; la classe des admis se choisit.
        const meme = p.destinations.find((d) => d.classe === p.classe)?.classeId ?? null;
        this.versAdmis.set(null);
        this.versRedouble.set(meme);
        this.choix.set(Object.fromEntries(p.lignes.map((l) => [l.eleveId, { decision: l.propose ?? null, classeId: l.propose === 'REDOUBLE' ? meme : null }])));
        this.passage.set(p);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  compte(d: DecisionPassage): number {
    return Object.values(this.choix()).filter((c) => c.decision === d).length;
  }

  decider(eleveId: number, decision: DecisionPassage | null): void {
    const classeId = decision === 'ADMIS' ? this.versAdmis() : decision === 'REDOUBLE' ? this.versRedouble() : null;
    this.choix.update((c) => ({ ...c, [eleveId]: { decision, classeId } }));
  }

  affecter(eleveId: number, classeId: number | null): void {
    this.choix.update((c) => ({ ...c, [eleveId]: { ...c[eleveId], classeId } }));
  }

  /** Meme classe pour tous les admis, ou tous les redoublants. */
  proposer(decision: DecisionPassage, classeId: number | null): void {
    this.choix.update((c) => Object.fromEntries(Object.entries(c).map(([id, x]) => [id, x.decision === decision ? { ...x, classeId } : x])));
  }

  appliquer(): void {
    const sansClasse = this.aEnvoyer().filter((l) => l.decision !== 'EXCLU' && !l.classeId).length;
    if (sansClasse && this.passage()!.destinations.length
      && !window.confirm(`${sansClasse} élève(s) admis ou redoublants n'ont pas de classe : ils ne seront pas réinscrits. Continuer ?`)) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.appliquerPassage({ classeId: this.ctx.classeId(), lignes: this.aEnvoyer() }).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.succes.set(`${r.reinscrits} élève(s) réinscrit(s)${r.sansSuite ? `, ${r.sansSuite} décision(s) sans réinscription` : ''}.`);
        this.relire();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  ouvrirAnnee(): void {
    const a = this.ctx.annee()!;
    const plusUn = (d: string) => `${+d.slice(0, 4) + 1}${d.slice(4) === '-02-29' ? '-02-28' : d.slice(4)}`;
    this.annee = { libelle: a.libelle.replace(/\d{4}/g, (n) => String(+n + 1)), debut: plusUn(a.debut), fin: plusUn(a.fin), copierFrais: true };
    this.erreurFormulaire.set(null);
    this.anneeOuverte.set(true);
  }

  preparer(): void {
    this.service.preparerAnnee({ anneeId: this.ctx.anneeId()!, ...this.annee }).subscribe({
      next: (a) => {
        this.anneeOuverte.set(false);
        // On reste sur l'annee qui se termine : c'est elle dont on decide les passages.
        this.ctx.charger(this.ctx.etablissement(), () => {
          this.relire();
          this.succes.set(`${a.libelle} est prête avec ses classes : choisissez maintenant les passages.`);
        });
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Création impossible.')
    });
  }
}
