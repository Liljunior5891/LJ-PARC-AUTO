import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  DonneesQuestion,
  ExamenDetail,
  ExamenResume,
  ExamenRequete,
  LIBELLES_PHASE,
  LIBELLES_REACTION,
  LIBELLES_TYPE_EXAMEN,
  QuestionExamen,
  ReactionSortie,
  StatutExamen,
  StructureEtablissement,
  TYPES_QUESTION,
  TypeExamen,
  TypeQuestion,
  libelleTypeQuestion
} from '../../../core/models/examen';
import { AuthService } from '../../../core/auth/auth.service';
import { DemandeConfirmation, OperationService } from '../../../core/operation/operation.service';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { ResultatImportQuestions } from '../../../core/models/examen';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { IconeTrait } from '../../../shared/icone-trait';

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

/**
 * Creation et modification d'un examen : reglages (fenetre, duree, bareme,
 * surveillance), questions de tous types et medias, publication.
 */
@Component({
  selector: 'app-edition-examen',
  imports: [SaisieNombre, FormsModule, RouterLink, Modale, IconeTrait],
  templateUrl: './edition-examen.html',
  styleUrl: './edition-examen.scss'
})
export class EditionExamen implements OnInit {
  private readonly service = inject(ExamenService);
  private readonly operation = inject(OperationService);
  readonly peutCorriger = inject(AuthService).aRole('ADMIN', 'PROF', 'CORRECTEUR');
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly detail = signal<ExamenDetail | null>(null);
  readonly structure = signal<StructureEtablissement | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly question = signal<QuestionSaisie | null>(null);
  readonly erreurQuestion = signal<string | null>(null);
  readonly aSupprimer = signal<'examen' | QuestionExamen | null>(null);
  readonly apercuMedia = signal<{ url: string; nature: string } | null>(null);

  readonly typesQuestion = TYPES_QUESTION;
  readonly libellesType = LIBELLES_TYPE_EXAMEN;
  readonly libellesPhase = LIBELLES_PHASE;
  readonly libellesReaction = LIBELLES_REACTION;
  readonly reactions: ReactionSortie[] = ['AVERTIR', 'VERROUILLER', 'SOUMETTRE'];
  readonly typesExamen: TypeExamen[] = ['DEVOIR', 'EXAMEN', 'ENTRAINEMENT', 'CONCOURS'];
  readonly libelleTypeQuestion = libelleTypeQuestion;

  f: ExamenRequete & { debutLocal: string; finLocal: string } = this.vide(0);
  readonly classesChoisies = signal<Set<number>>(new Set());

  readonly nouveau = computed(() => !this.detail());
  readonly modifiable = computed(() => !this.detail() || this.detail()!.resume.peutModifier);
  readonly figees = computed(() => !!this.detail()?.questionsFigees || this.detail()?.resume.statut === 'CLOS');
  readonly totalPoints = computed(() => (this.detail()?.questions ?? []).reduce((s, q) => s + Number(q.points), 0));
  readonly periodes = computed(() => (this.structure()?.annees ?? []).flatMap((a) => a.periodes.map((p) => ({ ...p, annee: a.libelle }))));

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id && id !== 'nouveau') {
      this.charger(Number(id));
    } else {
      const etab = this.service.etablissementCourant();
      if (!etab) {
        this.router.navigate(['/examen/examens']);
        return;
      }
      this.f = this.vide(etab);
      this.chargerStructure(etab);
    }
  }

  private charger(id: number): void {
    this.service.examen(id).subscribe({
      next: (d) => {
        this.appliquer(d);
        this.chargerStructure(d.resume.etablissementId);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Examen introuvable.')
    });
  }

  private chargerStructure(etablissementId: number): void {
    this.service.structure(etablissementId).subscribe({ next: (s) => this.structure.set(s) });
  }

  private appliquer(d: ExamenDetail): void {
    this.detail.set(d);
    const r = d.resume;
    this.f = {
      etablissementId: r.etablissementId, matiereId: r.matiereId, periodeId: r.periodeId ?? null, classes: r.classes.map((c) => c.id),
      titre: r.titre, consignes: d.consignes ?? '', type: r.type, debut: r.debut, fin: r.fin, dureeMinutes: r.dureeMinutes,
      noteSur: r.noteSur, coefficient: d.coefficient, codeAcces: d.codeAcces ?? '', melangerQuestions: d.melangerQuestions,
      melangerReponses: d.melangerReponses, retourArriere: d.retourArriere, pleinEcran: d.pleinEcran, bloquerCopier: d.bloquerCopier,
      filigrane: d.filigrane, reactionSortie: d.reactionSortie, sortiesTolerees: d.sortiesTolerees, camera: d.camera,
      cameraIntervalleSecondes: d.cameraIntervalleSecondes, tiersTempsPourcent: d.tiersTempsPourcent,
      entreeQr: d.entreeQr, anonymat: d.anonymat, doubleCorrection: d.doubleCorrection, ecartArbitrage: d.ecartArbitrage,
      certificat: d.certificat, seuilCertificat: d.seuilCertificat ?? null, intituleCertificat: d.intituleCertificat ?? '',
      inscriptionPublique: d.inscriptionPublique, fraisInscription: d.fraisInscription ?? 0, placesMax: d.placesMax ?? null,
      debutLocal: this.versLocal(r.debut), finLocal: this.versLocal(r.fin)
    };
    this.classesChoisies.set(new Set(this.f.classes));
  }

  // ------------------------------------------------------------ reglages

  basculerClasse(id: number): void {
    this.classesChoisies.update((s) => {
      const n = new Set(s);
      if (n.has(id)) {
        n.delete(id);
      } else {
        n.add(id);
      }
      return n;
    });
  }

  // ------------------------------------------------------------ import Excel des questions

  readonly importQuestions = signal<ResultatImportQuestions | null>(null);
  readonly importEnCours = signal(false);

  modeleQuestions(): void {
    this.service.modeleQuestions().subscribe({ next: (b) => telecharger(b, 'modele-questions.xlsx') });
  }

  importerQuestions(evt: Event): void {
    const champ = evt.target as HTMLInputElement;
    const fichier = champ.files?.[0];
    const d = this.detail();
    champ.value = '';
    if (!fichier || !d) {
      return;
    }
    this.importEnCours.set(true);
    this.importQuestions.set(null);
    this.service.importerQuestions(d.resume.id, fichier).subscribe({
      next: (r) => {
        this.importEnCours.set(false);
        this.importQuestions.set(r);
        if (r.creees) {
          this.service.examen(d.resume.id).subscribe((x) => this.appliquer(x));
        }
      },
      error: (e) => {
        this.importEnCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Import impossible.');
      }
    });
  }

  genererCode(): void {
    this.service.codeAcces().subscribe({ next: (r) => (this.f.codeAcces = r.code) });
  }

  enregistrer(): void {
    if (this.enCours()) {
      return;
    }
    if (!this.f.matiereId || (!this.classesChoisies().size && !this.f.inscriptionPublique) || !this.f.debutLocal || !this.f.finLocal) {
      this.erreur.set('Choisissez la matiere, au moins une classe, et la fenetre de passation.');
      return;
    }
    const { debutLocal, finLocal, ...reste } = this.f;
    const requete: ExamenRequete = {
      ...reste, classes: [...this.classesChoisies()], debut: new Date(debutLocal).toISOString(), fin: new Date(finLocal).toISOString(),
      dureeMinutes: Number(this.f.dureeMinutes), noteSur: Number(this.f.noteSur), coefficient: Number(this.f.coefficient),
      sortiesTolerees: Number(this.f.sortiesTolerees), tiersTempsPourcent: Number(this.f.tiersTempsPourcent),
      cameraIntervalleSecondes: Number(this.f.cameraIntervalleSecondes), ecartArbitrage: Number(this.f.ecartArbitrage),
      seuilCertificat: this.f.seuilCertificat === null || (this.f.seuilCertificat as unknown) === '' ? null : Number(this.f.seuilCertificat),
      fraisInscription: Number(this.f.fraisInscription) || 0,
      placesMax: this.f.placesMax === null || (this.f.placesMax as unknown) === '' ? null : Number(this.f.placesMax),
      inscriptionPublique: this.f.type === 'CONCOURS' && this.f.inscriptionPublique
    };
    this.enCours.set(true);
    this.erreur.set(null);
    const id = this.detail()?.resume.id ?? null;
    this.service.enregistrerExamen(id, requete).subscribe({
      next: (d) => {
        this.enCours.set(false);
        this.appliquer(d);
        this.succes.set(id ? 'Reglages enregistres.' : 'Examen cree : ajoutez maintenant ses questions.');
        if (!id) {
          this.router.navigate(['/examen/examens', d.resume.id], { replaceUrl: true });
        }
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  async changerStatut(statut: StatutExamen): Promise<void> {
    const d = this.detail();
    if (!d) {
      return;
    }
    const absents = statut === 'CLOS' ? await this.absents(d.resume.id) : 0;
    if (!(await this.operation.confirmer(this.demandeStatut(d.resume, statut, absents)))) {
      return;
    }
    this.erreur.set(null);
    this.service.changerStatut(d.resume.id, statut).subscribe({
      next: (r) => {
        this.appliquer(r);
        this.succes.set(statut === 'PUBLIE' ? 'Examen publie : les eleves des classes choisies le voient dans leur espace.'
          : statut === 'CLOS' ? 'Examen clos : plus aucune copie ne peut commencer.' : 'Examen remis en brouillon.');
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Changement impossible.')
    });
  }

  /** Confirmation qui dit ce que le changement d'etat fait aux eleves. */
  private demandeStatut(r: ExamenResume, statut: StatutExamen, absents: number): DemandeConfirmation {
    const classes = r.classes.map((c) => c.nom).join(', ') || 'les candidats inscrits';
    const quand = (iso: string) => new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
    if (statut === 'PUBLIE' && r.statut === 'CLOS') {
      return { titre: "Rouvrir l'examen ?", libelleAction: 'Rouvrir',
        message: `Les eleves de ${classes} qui n'ont pas compose pourront de nouveau commencer, jusqu'au ${quand(r.fin)}.` };
    }
    if (statut === 'PUBLIE') {
      return { titre: "Publier l'examen ?", libelleAction: 'Publier',
        message: `${r.titre} (${r.questions} question(s), ${r.totalPoints} points) apparaitra dans l'espace des eleves de ${classes}, `
          + `qui pourront le commencer du ${quand(r.debut)} au ${quand(r.fin)}. Les questions ne changent plus des qu'un eleve a commence.` };
    }
    if (statut === 'CLOS') {
      return { titre: "Clore l'examen ?", libelleAction: 'Clore', danger: absents > 0,
        message: 'Plus aucun eleve ne pourra commencer, meme avant la fermeture prevue. Ceux qui composent deja finissent normalement.'
          + (absents > 0 ? ` ${absents} eleve(s) n'ont pas encore commence et seront comptes absents.` : '') };
    }
    return { titre: "Remettre l'examen en brouillon ?", libelleAction: 'Remettre en brouillon',
      message: "Il disparait de l'espace des eleves jusqu'a sa prochaine publication." };
  }

  /** Eleves attendus qui n'ont pas encore commence (0 si le suivi ne repond pas). */
  private async absents(examenId: number): Promise<number> {
    try {
      const s = await firstValueFrom(this.service.suivi(examenId));
      return Math.max(0, s.attendus - s.commences);
    } catch {
      return 0;
    }
  }

  confirmerSuppression(): void {
    const cible = this.aSupprimer();
    const d = this.detail();
    if (!cible || !d) {
      return;
    }
    if (cible === 'examen') {
      this.service.supprimerExamen(d.resume.id).subscribe({
        next: () => this.router.navigate(['/examen/examens']),
        error: (e) => {
          this.aSupprimer.set(null);
          this.erreur.set(e?.error?.message ?? 'Suppression impossible.');
        }
      });
    } else {
      this.service.supprimerQuestion(d.resume.id, cible.id).subscribe({
        next: () => {
          this.aSupprimer.set(null);
          this.charger(d.resume.id);
        },
        error: (e) => {
          this.aSupprimer.set(null);
          this.erreur.set(e?.error?.message ?? 'Suppression impossible.');
        }
      });
    }
  }

  // ------------------------------------------------------------ questions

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

  /** Choix en images d'une question, pour les vignettes de la liste. */
  imagesDe(x: QuestionExamen): { id: string; image: string; lettre: string; bonne: boolean }[] {
    return (x.donnees.choix ?? []).flatMap((c, i) => c.image
      ? [{ id: c.id, image: c.image, lettre: String.fromCharCode(65 + i), bonne: (x.donnees.bonnes ?? []).includes(c.id) }] : []);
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
    const d = this.detail();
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
    this.enCours.set(true);
    this.service.enregistrerQuestion(d.resume.id, q.id, {
      type: q.type, enonce: q.enonce, points: Number(q.points) || 0,
      dureeSecondes: q.dureeSecondes ? Number(q.dureeSecondes) : null, donnees, explication: q.explication || null
    }).subscribe({
      next: () => {
        this.enCours.set(false);
        this.question.set(null);
        this.charger(d.resume.id);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurQuestion.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  deplacerQuestion(i: number, sens: number): void {
    const d = this.detail();
    if (!d) {
      return;
    }
    const ids = d.questions.map((q) => q.id);
    const j = i + sens;
    if (j < 0 || j >= ids.length) {
      return;
    }
    [ids[i], ids[j]] = [ids[j], ids[i]];
    this.service.reordonner(d.resume.id, ids).subscribe({
      next: () => this.charger(d.resume.id),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Deplacement impossible.')
    });
  }

  joindre(x: QuestionExamen, evenement: Event): void {
    const d = this.detail();
    const fichier = (evenement.target as HTMLInputElement).files?.[0];
    if (!d || !fichier) {
      return;
    }
    this.service.joindreMedia(d.resume.id, x.id, fichier).subscribe({
      next: () => this.charger(d.resume.id),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Envoi du fichier impossible.')
    });
  }

  retirerMedia(x: QuestionExamen): void {
    const d = this.detail();
    if (d) {
      this.service.retirerMedia(d.resume.id, x.id).subscribe({ next: () => this.charger(d.resume.id) });
    }
  }

  voirMedia(x: QuestionExamen): void {
    const d = this.detail();
    if (!d || !x.mediaNature) {
      return;
    }
    this.service.media(d.resume.id, x.id).subscribe({
      next: (blob) => this.apercuMedia.set({ url: URL.createObjectURL(blob), nature: x.mediaNature! })
    });
  }

  fermerApercu(): void {
    const a = this.apercuMedia();
    if (a) {
      URL.revokeObjectURL(a.url);
    }
    this.apercuMedia.set(null);
  }

  /** Resume lisible de la bonne reponse, sous l'enonce. */
  resumeReponse(x: QuestionExamen): string {
    const d = x.donnees;
    switch (x.type) {
      case 'QCM_UNIQUE':
      case 'QCM_MULTIPLE':
        return (d.choix ?? []).map((c, i) => ({ c, nom: c.texte || 'Image ' + String.fromCharCode(65 + i) }))
          .filter((x) => (d.bonnes ?? []).includes(x.c.id)).map((x) => x.nom).join(' ; ');
      case 'VRAI_FAUX':
        return d.bonne ? 'Vrai' : 'Faux';
      case 'REPONSE_COURTE':
        return (d.acceptees ?? []).join(' / ');
      case 'NUMERIQUE':
        return `${d.valeur}${d.unite ? ' ' + d.unite : ''}${d.tolerance ? ' (± ' + d.tolerance + ')' : ''}`;
      case 'APPARIEMENT':
        return (d.paires ?? []).map((p) => `${p.gauche} → ${p.droite}`).join(' ; ');
      case 'ORDRE':
        return (d.elements ?? []).map((e) => e.texte).join(' → ');
      case 'TEXTE_A_TROUS':
        return (d.trous ?? []).map((t) => `[${t.id}] ${t.acceptees.join(' / ')}`).join(' ; ');
      case 'REDACTION':
        return d.motsMax ? `${d.motsMax} mots au plus · correction a la main` : 'Correction a la main';
      case 'FICHIER':
        return (d.extensions?.length ? d.extensions.join(', ') : 'Tout fichier') + ' · correction a la main';
    }
  }

  // ------------------------------------------------------------ outils

  private nouvelId(pris: string[]): string {
    for (let i = 0; i < 100; i++) {
      const id = i < 26 ? String.fromCharCode(97 + i) : `x${i}`;
      if (!pris.includes(id)) {
        return id;
      }
    }
    return `x${Date.now() % 100000}`;
  }

  /** Date ISO vers la valeur d'un champ datetime-local (heure de l'appareil). */
  private versLocal(iso: string): string {
    const d = new Date(iso);
    const z = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${z(d.getMonth() + 1)}-${z(d.getDate())}T${z(d.getHours())}:${z(d.getMinutes())}`;
  }

  private saisieVide(type: TypeQuestion): QuestionSaisie {
    return { id: null, type, enonce: '', points: 1, dureeSecondes: null, explication: '', choix: [], partiel: false, bonneVF: null,
      acceptees: '', sensibleCasse: false, valeur: null, tolerance: null, unite: '', paires: [], elements: [], texte: '', trous: {},
      motsMax: null, extensions: '' };
  }

  private vide(etablissementId: number): ExamenRequete & { debutLocal: string; finLocal: string } {
    const debut = new Date(Date.now() + 24 * 3600_000);
    debut.setHours(8, 0, 0, 0);
    const fin = new Date(debut.getTime() + 4 * 3600_000);
    return {
      etablissementId, matiereId: null, periodeId: null, classes: [], titre: '', consignes: '', type: 'EXAMEN',
      debut: debut.toISOString(), fin: fin.toISOString(), dureeMinutes: 60, noteSur: 20, coefficient: 1, codeAcces: '',
      melangerQuestions: true, melangerReponses: true, retourArriere: true, pleinEcran: true, bloquerCopier: true, filigrane: true,
      reactionSortie: 'AVERTIR', sortiesTolerees: 3, camera: false, cameraIntervalleSecondes: 60, tiersTempsPourcent: 33,
      entreeQr: false, anonymat: false, doubleCorrection: false, ecartArbitrage: 2,
      certificat: false, seuilCertificat: null, intituleCertificat: '', inscriptionPublique: false, fraisInscription: 0, placesMax: null,
      debutLocal: this.versLocal(debut.toISOString()), finLocal: this.versLocal(fin.toISOString())
    };
  }
}
