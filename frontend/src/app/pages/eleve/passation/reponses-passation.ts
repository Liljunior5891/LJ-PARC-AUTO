import { Injectable, inject, signal } from '@angular/core';
import { QuestionEleve } from '../../../core/models/examen';
import { EspaceEleveService } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { CopieOuverte } from './copie-ouverte';
import { EnvoiPassation } from './envoi-passation';

type Segment = { texte: string } | { trou: string };

/** Reponses de l'eleve, selon le type de chaque question. */
@Injectable()
export class ReponsesPassation {
  private readonly service = inject(EspaceEleveService);
  private readonly horsLigne = inject(ExamenHorsLigneService);
  private readonly copie = inject(CopieOuverte);
  private readonly envoi = inject(EnvoiPassation);

  readonly envoiFichier = signal<number | null>(null);

  estClose(q: QuestionEleve): boolean {
    return !!this.copie.c?.questionsCloses.includes(q.id);
  }

  valeur(q: QuestionEleve): unknown {
    return this.copie.c?.reponses[String(q.id)]?.valeur ?? null;
  }

  estRepondue(q: QuestionEleve): boolean {
    const v = this.valeur(q);
    if (v === null || v === undefined || v === '') {
      return false;
    }
    if (Array.isArray(v)) {
      return v.length > 0;
    }
    if (typeof v === 'object') {
      return Object.values(v as object).some((x) => x !== null && String(x).trim() !== '');
    }
    return String(v).trim() !== '';
  }

  nonRepondues(): number {
    return (this.copie.p?.questions ?? []).filter((q) => !this.estRepondue(q)).length;
  }

  repondre(q: QuestionEleve, valeur: unknown): void {
    if (!this.copie.c || !this.copie.active || this.estClose(q)) {
      return;
    }
    this.copie.c.reponses[String(q.id)] = {
      valeur, reponduLe: new Date(Date.now() + this.copie.c.decalage).toISOString(), envoyee: false
    };
    this.copie.garder();
    this.envoi.prevoirSynchro();
  }

  cocherMultiple(q: QuestionEleve, id: string): void {
    const actuel = (this.valeur(q) as string[] | null) ?? [];
    this.repondre(q, actuel.includes(id) ? actuel.filter((x) => x !== id) : [...actuel, id]);
  }

  /** Question dont au moins un choix est une image : affichee en grille de vignettes. */
  enImages(q: QuestionEleve): boolean {
    return !!q.contenu.choix?.some((c) => !!c.image);
  }

  lettre(i: number): string {
    return String.fromCharCode(65 + i);
  }

  coche(q: QuestionEleve, id: string): boolean {
    return ((this.valeur(q) as string[] | null) ?? []).includes(id);
  }

  apparier(q: QuestionEleve, gauche: string, droite: string): void {
    const actuel = { ...((this.valeur(q) as Record<string, string> | null) ?? {}) };
    actuel[gauche] = droite;
    this.repondre(q, actuel);
  }

  paire(q: QuestionEleve, gauche: string): string {
    return ((this.valeur(q) as Record<string, string> | null) ?? {})[gauche] ?? '';
  }

  ordreActuel(q: QuestionEleve): { id: string; texte: string }[] {
    const elements = q.contenu.elements ?? [];
    const v = this.valeur(q) as string[] | null;
    if (!v || v.length !== elements.length) {
      return elements;
    }
    return v.map((id) => elements.find((e) => e.id === id)!).filter(Boolean);
  }

  deplacer(q: QuestionEleve, i: number, sens: number): void {
    const ids = this.ordreActuel(q).map((e) => e.id);
    const j = i + sens;
    if (j < 0 || j >= ids.length) {
      return;
    }
    [ids[i], ids[j]] = [ids[j], ids[i]];
    this.repondre(q, ids);
  }

  segments(q: QuestionEleve): Segment[] {
    const texte = q.contenu.texte ?? '';
    const morceaux = texte.split(/\[\[([A-Za-z0-9_-]{1,10})]]/);
    return morceaux.map((m, i) => (i % 2 === 1 ? { trou: m } : { texte: m })).filter((s) => !('texte' in s) || s.texte !== '');
  }

  estTrou(s: Segment): s is { trou: string } {
    return 'trou' in s;
  }

  remplirTrou(q: QuestionEleve, id: string, texte: string): void {
    const actuel = { ...((this.valeur(q) as Record<string, string> | null) ?? {}) };
    actuel[id] = texte;
    this.repondre(q, actuel);
  }

  trou(q: QuestionEleve, id: string): string {
    return ((this.valeur(q) as Record<string, string> | null) ?? {})[id] ?? '';
  }

  mots(q: QuestionEleve): number {
    const v = this.valeur(q);
    return typeof v === 'string' ? v.trim().split(/\s+/).filter(Boolean).length : 0;
  }

  texte(q: QuestionEleve): string {
    const v = this.valeur(q);
    return v === null || v === undefined ? '' : String(v);
  }

  deposer(q: QuestionEleve, evenement: Event): void {
    const fichier = (evenement.target as HTMLInputElement).files?.[0];
    if (!fichier || !this.copie.c || !this.copie.active) {
      return;
    }
    if (!this.copie.enLigne() || this.copie.copieId < 0) {
      // Sans reseau : le fichier attend sur l'appareil, avec l'heure ou il a ete choisi.
      if (fichier.size > 10 * 1024 * 1024) {
        this.copie.avertissement.set('Fichier trop lourd : 10 Mo au plus.');
        return;
      }
      const le = new Date(Date.now() + this.copie.c.decalage).toISOString();
      this.horsLigne.ajouterAttente({ examenId: this.copie.c.passation.examenId, type: 'FICHIER', questionId: q.id, nom: fichier.name,
        contenu: fichier, le }).then(() => {
        this.copie.c!.reponses[String(q.id)] = { valeur: fichier.name, reponduLe: le, envoyee: true };
        this.copie.garder();
        this.copie.avertissement.set('Fichier garde sur cet appareil : il sera envoye au retour de la connexion.');
      }).catch(() => this.copie.avertissement.set('Fichier impossible a garder sur cet appareil.'));
      return;
    }
    this.envoiFichier.set(q.id);
    this.service.deposerFichier(this.copie.copieId, q.id, fichier, fichier.name).subscribe({
      next: () => {
        this.envoiFichier.set(null);
        this.copie.c!.reponses[String(q.id)] = { valeur: fichier.name, reponduLe: new Date().toISOString(), envoyee: true };
        this.copie.garder();
      },
      error: (e) => {
        this.envoiFichier.set(null);
        this.copie.avertissement.set(e?.error?.message ?? 'Envoi du fichier impossible.');
      }
    });
  }
}
