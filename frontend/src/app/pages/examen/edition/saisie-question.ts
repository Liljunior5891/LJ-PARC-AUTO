import { Injectable, inject, signal } from '@angular/core';
import { DonneesQuestion, QuestionExamen, TypeQuestion } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { ExamenEdite } from './examen-edite';

/** Question en cours d'edition : tous les champs de tous les types, convertis a l'enregistrement. */
interface QuestionSaisie {
  id: number | null;
  type: TypeQuestion;
  enonce: string;
  points: number;
  dureeSecondes: number | null;
  explication: string;
  choix: { id: string; texte: string; bonne: boolean; image?: string | null }[];
  partiel: boolean;
  bonneVF: boolean | null;
  acceptees: string;
  sensibleCasse: boolean;
  valeur: number | null;
  tolerance: number | null;
  unite: string;
  paires: { id: string; gauche: string; droite: string }[];
  elements: { id: string; texte: string }[];
  texte: string;
  trous: Record<string, string>;
  motsMax: number | null;
  extensions: string;
}

/** La question en cours de saisie, tous types confondus, convertie a l'enregistrement. */
@Injectable()
export class SaisieQuestion {
  private readonly service = inject(ExamenService);
  private readonly examen = inject(ExamenEdite);

  readonly question = signal<QuestionSaisie | null>(null);
  readonly erreurQuestion = signal<string | null>(null);

  nouvelleQuestion(type: TypeQuestion): void {
    const q = this.saisieVide(type);
    if (type === 'QCM_UNIQUE' || type === 'QCM_MULTIPLE') {
      q.choix = ['a', 'b', 'c', 'd'].map((id) => ({ id, texte: '', bonne: false }));
    }
    if (type === 'APPARIEMENT') {
      q.paires = ['1', '2', '3'].map((id) => ({ id, gauche: '', droite: '' }));
    }
    if (type === 'ORDRE') {
      q.elements = ['a', 'b', 'c'].map((id) => ({ id, texte: '' }));
    }
    this.erreurQuestion.set(null);
    this.question.set(q);
  }

  modifierQuestion(x: QuestionExamen): void {
    const d = x.donnees;
    const q = this.saisieVide(x.type);
    Object.assign(q, {
      id: x.id, enonce: x.enonce, points: x.points, dureeSecondes: x.dureeSecondes ?? null, explication: x.explication ?? '',
      choix: (d.choix ?? []).map((c) => ({ ...c, bonne: (d.bonnes ?? []).includes(c.id) })),
      partiel: !!d.partiel, bonneVF: d.bonne ?? null, acceptees: (d.acceptees ?? []).join('\n'), sensibleCasse: !!d.sensibleCasse,
      valeur: d.valeur ?? null, tolerance: d.tolerance ?? null, unite: d.unite ?? '',
      paires: (d.paires ?? []).map((p) => ({ ...p })), elements: (d.elements ?? []).map((e) => ({ ...e })), texte: d.texte ?? '',
      trous: Object.fromEntries((d.trous ?? []).map((t) => [t.id, t.acceptees.join(' | ')])),
      motsMax: d.motsMax ?? null, extensions: (d.extensions ?? []).join(', ')
    });
    this.erreurQuestion.set(null);
    this.question.set(q);
  }

  /** Image d'un choix : reduite dans le navigateur (420 px, JPEG) pour rester legere chez l'eleve. */
  choisirImage(c: QuestionSaisie['choix'][number], evt: Event): void {
    const champ = evt.target as HTMLInputElement;
    const fichier = champ.files?.[0];
    champ.value = '';
    if (!fichier) {
      return;
    }
    const url = URL.createObjectURL(fichier);
    const img = new Image();
    img.onload = () => {
      const echelle = Math.min(1, 420 / Math.max(img.width, img.height));
      const toile = document.createElement('canvas');
      toile.width = Math.round(img.width * echelle);
      toile.height = Math.round(img.height * echelle);
      const ctx = toile.getContext('2d')!;
      ctx.fillStyle = '#fff';
      ctx.fillRect(0, 0, toile.width, toile.height);
      ctx.drawImage(img, 0, 0, toile.width, toile.height);
      c.image = toile.toDataURL('image/jpeg', 0.82);
      URL.revokeObjectURL(url);
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      this.erreurQuestion.set('Image illisible : choisissez un PNG ou un JPEG.');
    };
    img.src = url;
  }

  ajouterChoix(q: QuestionSaisie): void {
    q.choix.push({ id: this.nouvelId(q.choix.map((c) => c.id)), texte: '', bonne: false });
  }

  ajouterPaire(q: QuestionSaisie): void {
    q.paires.push({ id: this.nouvelId(q.paires.map((p) => p.id)), gauche: '', droite: '' });
  }

  ajouterElement(q: QuestionSaisie): void {
    q.elements.push({ id: this.nouvelId(q.elements.map((e) => e.id)), texte: '' });
  }

  retirer<T>(liste: T[], i: number): void {
    liste.splice(i, 1);
  }

  deplacer<T>(liste: T[], i: number, sens: number): void {
    const j = i + sens;
    if (j >= 0 && j < liste.length) {
      [liste[i], liste[j]] = [liste[j], liste[i]];
    }
  }

  bonneUnique(q: QuestionSaisie, id: string): void {
    q.choix.forEach((c) => (c.bonne = c.id === id));
  }

  /** Trous marques [[1]], [[2]]... dans le texte, dans l'ordre. */
  trousDuTexte(q: QuestionSaisie): string[] {
    return [...new Set([...q.texte.matchAll(/\[\[([A-Za-z0-9_-]{1,10})]]/g)].map((m) => m[1]))];
  }

  ajouterTrou(q: QuestionSaisie): void {
    const n = this.trousDuTexte(q).length + 1;
    q.texte = `${q.texte}${q.texte && !q.texte.endsWith(' ') ? ' ' : ''}[[${n}]]`;
  }

  enregistrerQuestion(): void {
    const q = this.question();
    const d = this.examen.detail();
    if (!q || !d) {
      return;
    }
    let donnees: DonneesQuestion = {};
    switch (q.type) {
      case 'QCM_UNIQUE':
      case 'QCM_MULTIPLE':
        donnees = { choix: q.choix.map(({ id, texte, image }) => (image ? { id, texte, image } : { id, texte })), bonnes: q.choix.filter((c) => c.bonne).map((c) => c.id),
          partiel: q.partiel };
        break;
      case 'VRAI_FAUX':
        donnees = q.bonneVF === null ? {} : { bonne: q.bonneVF };
        break;
      case 'REPONSE_COURTE':
        donnees = { acceptees: q.acceptees.split('\n').map((s) => s.trim()).filter(Boolean), sensibleCasse: q.sensibleCasse };
        break;
      case 'NUMERIQUE':
        donnees = { valeur: q.valeur === null || (q.valeur as unknown) === '' ? null : Number(q.valeur),
          tolerance: Number(q.tolerance) || 0, unite: q.unite };
        break;
      case 'APPARIEMENT':
        donnees = { paires: q.paires };
        break;
      case 'ORDRE':
        donnees = { elements: q.elements };
        break;
      case 'TEXTE_A_TROUS':
        donnees = { texte: q.texte, sensibleCasse: q.sensibleCasse,
          trous: this.trousDuTexte(q).map((id) => ({ id, acceptees: (q.trous[id] ?? '').split('|').map((s) => s.trim()).filter(Boolean) })) };
        break;
      case 'REDACTION':
        donnees = q.motsMax ? { motsMax: Number(q.motsMax) } : {};
        break;
      case 'FICHIER':
        donnees = { extensions: q.extensions.split(/[,\s]+/).map((s) => s.trim()).filter(Boolean) };
        break;
    }
    this.examen.enCours.set(true);
    this.service.enregistrerQuestion(d.resume.id, q.id, {
      type: q.type, enonce: q.enonce, points: Number(q.points) || 0,
      dureeSecondes: q.dureeSecondes ? Number(q.dureeSecondes) : null, donnees, explication: q.explication || null
    }).subscribe({
      next: () => {
        this.examen.enCours.set(false);
        this.question.set(null);
        this.examen.charger(d.resume.id);
      },
      error: (e) => {
        this.examen.enCours.set(false);
        this.erreurQuestion.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  private nouvelId(pris: string[]): string {
    for (let i = 0; i < 100; i++) {
      const id = i < 26 ? String.fromCharCode(97 + i) : `x${i}`;
      if (!pris.includes(id)) {
        return id;
      }
    }
    return `x${Date.now() % 100000}`;
  }

  private saisieVide(type: TypeQuestion): QuestionSaisie {
    return { id: null, type, enonce: '', points: 1, dureeSecondes: null, explication: '', choix: [], partiel: false, bonneVF: null,
      acceptees: '', sensibleCasse: false, valeur: null, tolerance: null, unite: '', paires: [], elements: [], texte: '', trous: {},
      motsMax: null, extensions: '' };
  }
}
