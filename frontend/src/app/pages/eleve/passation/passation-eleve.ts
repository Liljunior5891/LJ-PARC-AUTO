import { Component, HostListener, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { EtatCopie, Passation, QuestionEleve } from '../../../core/models/examen';
import { CopieLocale, EspaceEleveService, LotCopie } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { telecharger } from '../../../core/services/examen.service';

/** Laisse au surveillant le temps de donner un code de prolongation avant la remise automatique. */
const GRACE_SECONDES = 120;

type Segment = { texte: string } | { trou: string };

/**
 * Ecran de passation. Tout ce que fait l'eleve est garde sur l'appareil
 * d'abord (reponses, sorties, remise), puis envoye au serveur des que le reseau
 * le permet : une coupure ne fait rien perdre et ne bloque pas l'examen.
 * <p>
 * Surveillance : plein ecran, sortie de l'onglet ou de l'application, copier-
 * coller, clic droit, raccourcis et impression sont detectes et notes. Les
 * captures d'ecran ne peuvent pas etre bloquees par un navigateur ; le filigrane
 * au nom de l'eleve rend toute photo de l'ecran reconnaissable.
 */
@Component({
  selector: 'app-passation-eleve',
  imports: [FormsModule],
  templateUrl: './passation-eleve.html',
  styleUrl: './passation-eleve.scss'
})
export class PassationEleve implements OnInit, OnDestroy {
  private readonly service = inject(EspaceEleveService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly horsLigne = inject(ExamenHorsLigneService);

  /** Copie gardee sur l'appareil ; modifiee sur place puis enregistree par {@link garder}. */
  c: CopieLocale | null = null;
  readonly maintenant = signal(Date.now());
  readonly enLigne = signal(navigator.onLine);
  readonly envoiEnAttente = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly avertissement = signal<string | null>(null);
  readonly horsPleinEcran = signal(false);
  readonly confirmation = signal(false);
  readonly terminee = signal<{ tardive: boolean } | null>(null);
  readonly sessionExpiree = signal(false);
  readonly medias = signal<Record<number, string>>({});
  readonly envoiFichier = signal<number | null>(null);

  private copieId = 0;
  private enSynchro = false;
  private sortieEnCours = false;
  private tic = 0;
  private dernierRaccourci = 0;
  private minuterie?: ReturnType<typeof setInterval>;
  private synchroPrevue?: ReturnType<typeof setTimeout>;
  private readonly pleinEcranPossible = !!document.fullscreenEnabled;
  private flux: MediaStream | null = null;
  private video: HTMLVideoElement | null = null;
  private minuteriePhotos?: ReturnType<typeof setInterval>;
  readonly cameraRefusee = signal(false);
  /** Temps ecoule : la remise part apres le delai de grace, sauf code de prolongation. */
  readonly graceJusqua = signal<number | null>(null);
  readonly saisieCode = signal(false);
  readonly messageCode = signal<string | null>(null);
  readonly batterieFaible = signal<number | null>(null);
  codeProlongation = '';
  private dernierPerf = performance.now();
  private dernierDate = Date.now();

  // ------------------------------------------------------------ cycle de vie

  ngOnInit(): void {
    this.copieId = Number(this.route.snapshot.paramMap.get('copieId'));
    if (!this.service.jeton && !this.service.lireCopie(this.copieId)) {
      this.router.navigate(['/eleve'], { replaceUrl: true });
      return;
    }
    this.c = this.service.lireCopie(this.copieId);
    if (this.c) {
      this.chargerMedias(this.c.passation);
    }
    if (this.copieId < 0) {
      // Copie commencee avec le sujet telecharge : le serveur l'apprendra au retour du reseau.
      this.synchroniser();
    } else {
      this.rafraichirDepuisServeur();
    }
    this.minuterie = setInterval(() => this.chaqueSeconde(), 1000);
    this.surveillerBatterie();
    if (this.c?.entree) {
      this.demarrerCamera();
    }
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
    clearTimeout(this.synchroPrevue);
    this.arreterCamera();
    Object.values(this.medias()).forEach((u) => URL.revokeObjectURL(u));
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => undefined);
    }
  }

  /** Relit la copie au serveur (temps ajoute, deblocage) sans perdre ce qui n'est pas encore envoye. */
  private rafraichirDepuisServeur(): void {
    if (!this.service.jeton || this.copieId < 0) {
      return;
    }
    this.service.reprendre(this.copieId).subscribe({
      next: (p) => {
        const decalage = new Date(p.maintenant).getTime() - Date.now();
        if (!this.c) {
          this.c = {
            passation: p, decalage, incidents: [], sorties: p.sorties, position: 0, tempsQuestions: {}, questionsCloses: [],
            verrouillee: p.statut === 'VERROUILLEE', remise: null, entree: false,
            reponses: Object.fromEntries(p.reponses.map((r) => [String(r.questionId),
              { valeur: r.valeur, reponduLe: r.reponduLe ?? p.maintenant, envoyee: true }]))
          };
          this.chargerMedias(p);
        } else {
          this.c.passation = { ...p, reponses: [] };
          this.c.decalage = decalage;
          this.c.sorties = Math.max(this.c.sorties, p.sorties);
          if (!this.aEnvoyer()) {
            this.c.verrouillee = p.statut === 'VERROUILLEE';
          }
          // Reponses connues du serveur mais pas de l'appareil (autre appareil, cache vide).
          for (const r of p.reponses) {
            if (!this.c.reponses[String(r.questionId)]) {
              this.c.reponses[String(r.questionId)] = { valeur: r.valeur, reponduLe: r.reponduLe ?? p.maintenant, envoyee: true };
            }
          }
        }
        this.garder();
        this.synchroniser();
      },
      error: (e) => {
        if (e?.status === 401) {
          this.sessionExpiree.set(true);
        } else if (e?.status === 409 && !this.c?.remise) {
          // Copie deja remise (par le serveur ou un surveillant).
          this.terminer(false);
        } else if (!this.c) {
          this.erreur.set(e?.status === 0 ? 'Pas de connexion internet : impossible d\'ouvrir la copie.'
            : e?.error?.message ?? 'Copie introuvable.');
        }
      }
    });
  }

  // ------------------------------------------------------------ etat derive

  get p(): Passation | null {
    return this.c?.passation ?? null;
  }

  get question(): QuestionEleve | null {
    return this.p?.questions[this.c!.position] ?? null;
  }

  /** La copie accepte des reponses : entree, ni bloquee, ni remise, ni terminee. */
  get active(): boolean {
    return !!this.c && this.c.entree && !this.c.verrouillee && !this.c.remise && !this.terminee() && this.graceJusqua() === null;
  }

  restantMs(): number {
    if (!this.c) {
      return 0;
    }
    // L'heure du telephone peut etre reculee : le temps mesure sur l'appareil depuis le depart l'emporte.
    const estime = Math.max(this.maintenant() + this.c.decalage,
      new Date(this.c.passation.commenceeLe).getTime() + (this.c.ecouleMs ?? 0));
    return new Date(this.c.passation.finPrevue).getTime() - estime;
  }

  graceRestante(): number {
    const g = this.graceJusqua();
    return g === null ? 0 : Math.max(0, Math.ceil((g - this.maintenant()) / 1000));
  }

  chrono(): string {
    const s = Math.max(0, Math.floor(this.restantMs() / 1000));
    const h = Math.floor(s / 3600);
    const m = Math.floor((s % 3600) / 60);
    const z = (n: number) => String(n).padStart(2, '0');
    return h ? `${h}:${z(m)}:${z(s % 60)}` : `${z(m)}:${z(s % 60)}`;
  }

  tempsQuestionRestant(q: QuestionEleve): number | null {
    if (!q.dureeSecondes || !this.c) {
      return null;
    }
    return Math.max(0, q.dureeSecondes - (this.c.tempsQuestions[String(q.id)] ?? 0));
  }

  estClose(q: QuestionEleve): boolean {
    return !!this.c?.questionsCloses.includes(q.id);
  }

  valeur(q: QuestionEleve): unknown {
    return this.c?.reponses[String(q.id)]?.valeur ?? null;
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
    return (this.p?.questions ?? []).filter((q) => !this.estRepondue(q)).length;
  }

  aEnvoyer(): boolean {
    return !!this.c && (Object.values(this.c.reponses).some((r) => !r.envoyee) || this.c.incidents.some((i) => !i.envoye)
      || !!this.c.remise || (this.c.prolongations ?? []).some((x) => !x.envoye) || this.copieId < 0);
  }

  filigrane(): string[] {
    const p = this.p;
    if (!p) {
      return [];
    }
    const heure = new Date(this.maintenant()).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    return Array.from({ length: 48 }, () => `${p.eleve} · ${p.matricule} · ${heure}`);
  }

  // ------------------------------------------------------------ entree et navigation

  entrer(): void {
    if (!this.c) {
      return;
    }
    if (this.p?.pleinEcran && this.pleinEcranPossible) {
      document.documentElement.requestFullscreen().catch(() => undefined);
    }
    this.c.entree = true;
    this.garder();
    this.demarrerCamera();
  }

  revenirPleinEcran(): void {
    document.documentElement.requestFullscreen().then(() => this.horsPleinEcran.set(false)).catch(() => undefined);
  }

  aller(i: number): void {
    if (!this.c || !this.p || i < 0 || i >= this.p.questions.length) {
      return;
    }
    if (!this.p.retourArriere && i < this.c.position) {
      return;
    }
    this.c.position = i;
    this.garder();
  }

  // ------------------------------------------------------------ reponses

  repondre(q: QuestionEleve, valeur: unknown): void {
    if (!this.c || !this.active || this.estClose(q)) {
      return;
    }
    this.c.reponses[String(q.id)] = {
      valeur, reponduLe: new Date(Date.now() + this.c.decalage).toISOString(), envoyee: false
    };
    this.garder();
    this.prevoirSynchro();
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
    if (!fichier || !this.c || !this.active) {
      return;
    }
    if (!this.enLigne() || this.copieId < 0) {
      // Sans reseau : le fichier attend sur l'appareil, avec l'heure ou il a ete choisi.
      if (fichier.size > 10 * 1024 * 1024) {
        this.avertissement.set('Fichier trop lourd : 10 Mo au plus.');
        return;
      }
      const le = new Date(Date.now() + this.c.decalage).toISOString();
      this.horsLigne.ajouterAttente({ examenId: this.c.passation.examenId, type: 'FICHIER', questionId: q.id, nom: fichier.name,
        contenu: fichier, le }).then(() => {
        this.c!.reponses[String(q.id)] = { valeur: fichier.name, reponduLe: le, envoyee: true };
        this.garder();
        this.avertissement.set('Fichier garde sur cet appareil : il sera envoye au retour de la connexion.');
      }).catch(() => this.avertissement.set('Fichier impossible a garder sur cet appareil.'));
      return;
    }
    this.envoiFichier.set(q.id);
    this.service.deposerFichier(this.copieId, q.id, fichier, fichier.name).subscribe({
      next: () => {
        this.envoiFichier.set(null);
        this.c!.reponses[String(q.id)] = { valeur: fichier.name, reponduLe: new Date().toISOString(), envoyee: true };
        this.garder();
      },
      error: (e) => {
        this.envoiFichier.set(null);
        this.avertissement.set(e?.error?.message ?? 'Envoi du fichier impossible.');
      }
    });
  }

  // ------------------------------------------------------------ camera

  /**
   * Quand l'examen la demande : une photo de l'eleve toutes les N secondes,
   * envoyee si le reseau est la (hors ligne, la photo est simplement perdue).
   * Un refus est note au journal de la copie.
   */
  demarrerCamera(): void {
    const p = this.p ?? this.c?.passation;
    if (!p?.camera || this.flux || this.terminee()) {
      return;
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      this.cameraRefusee.set(true);
      this.incident('CAMERA_REFUSEE', 'Camera indisponible sur cet appareil');
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { width: 320, height: 240, facingMode: 'user' }, audio: false })
      .then((flux) => {
        this.flux = flux;
        this.cameraRefusee.set(false);
        const v = document.createElement('video');
        v.muted = true;
        v.playsInline = true;
        v.srcObject = flux;
        v.setAttribute('aria-label', 'Votre camera');
        Object.assign(v.style, {
          position: 'fixed', right: '12px', bottom: '12px', width: '96px', height: '72px', objectFit: 'cover',
          borderRadius: '8px', border: '2px solid #fff', boxShadow: '0 2px 8px rgba(0,0,0,.3)', zIndex: '60'
        });
        document.body.appendChild(v);
        v.play().catch(() => undefined);
        this.video = v;
        setTimeout(() => this.prendrePhoto(), 3000);
        this.minuteriePhotos = setInterval(() => this.prendrePhoto(), Math.max(15, p.cameraIntervalleSecondes) * 1000);
      })
      .catch((e) => {
        this.cameraRefusee.set(true);
        this.incident('CAMERA_REFUSEE', String(e?.name ?? 'Refus'));
      });
  }

  private prendrePhoto(): void {
    const v = this.video;
    if (!v || !v.videoWidth || !this.c || this.c.remise || this.terminee()) {
      return;
    }
    const toile = document.createElement('canvas');
    toile.width = 320;
    toile.height = Math.round(320 * v.videoHeight / v.videoWidth);
    toile.getContext('2d')?.drawImage(v, 0, 0, toile.width, toile.height);
    toile.toBlob((b) => {
      if (!b || !this.c) {
        return;
      }
      if (navigator.onLine && this.copieId > 0) {
        this.service.envoyerPhoto(this.copieId, b).subscribe({ error: () => undefined });
      } else {
        // Hors ligne : la photo attend sur l'appareil, envoyee avec son heure au retour du reseau.
        this.horsLigne.ajouterAttente({ examenId: this.c.passation.examenId, type: 'PHOTO', contenu: b,
          le: new Date(Date.now() + this.c.decalage).toISOString() }).catch(() => undefined);
      }
    }, 'image/jpeg', 0.6);
  }

  private arreterCamera(): void {
    clearInterval(this.minuteriePhotos);
    this.flux?.getTracks().forEach((t) => t.stop());
    this.flux = null;
    this.video?.remove();
    this.video = null;
  }

  // ------------------------------------------------------------ remise

  demanderRemise(): void {
    this.confirmation.set(true);
  }

  remettre(auto: boolean, motif?: string): void {
    if (!this.c || this.c.remise) {
      return;
    }
    this.confirmation.set(false);
    this.graceJusqua.set(null);
    this.c.remise = { auto, motif };
    this.garder();
    const h = this.c.horsLigne;
    if (h) {
      // Recu signe avec le secret de l'eleve : il prouve la remise meme si l'envoi part plus tard.
      const n = Object.keys(this.c.reponses).length;
      this.horsLigne.recu(h.secret, `recu:${h.examenId}:${n}:${new Date(Date.now() + this.c.decalage).toISOString().slice(0, 16)}`)
        .then((r) => {
          this.c!.recu = r;
          this.garder();
          this.synchroniser();
        }).catch(() => this.synchroniser());
      return;
    }
    this.synchroniser();
  }

  // ------------------------------------------------------------ codes du surveillant

  /** Codes du surveillant : copie commencee sans reseau, ou passee sur un kit de salle. */
  codesPossibles(): boolean {
    return !!this.c?.horsLigne || !!this.c?.passation.codesProlongation;
  }

  ouvrirSaisieCode(): void {
    this.codeProlongation = '';
    this.messageCode.set(null);
    this.saisieCode.set(true);
  }

  /** Code de prolongation : reconnu sur l'appareil pour une copie hors ligne, sinon verifie par le serveur. */
  async appliquerCode(): Promise<void> {
    const c = this.c;
    const code = this.codeProlongation.toUpperCase().replace(/[^A-Z0-9]/g, '');
    if (!c || c.remise || !code) {
      return;
    }
    c.prolongations ??= [];
    if (c.prolongations.some((x) => x.code === code)) {
      this.messageCode.set('Ce code a deja ete utilise sur cette copie.');
      return;
    }
    const h = c.horsLigne;
    if (h) {
      this.messageCode.set('Verification du code...');
      const minutes = await this.horsLigne.prolongation(h.sel, h.iterations, h.empreintes, code);
      if (minutes === null) {
        this.messageCode.set('Code incorrect : verifiez-le aupres du surveillant.');
        return;
      }
      // Meme plafond que le serveur : 60 minutes rendues par copie.
      const deja = c.prolongations.reduce((t, x) => t + (x.minutes ?? 0), 0);
      if (deja + minutes > 60) {
        this.messageCode.set('60 minutes ont deja ete rendues sur cette copie : voyez le surveillant.');
        return;
      }
      c.prolongations.push({ code, minutes, envoye: false });
      c.passation.finPrevue = new Date(new Date(c.passation.finPrevue).getTime() + minutes * 60000).toISOString();
      this.messageCode.set(null);
      this.saisieCode.set(false);
      this.graceJusqua.set(null);
      this.avertissement.set(`${minutes} minutes ajoutees par le surveillant.`);
    } else {
      if (!this.enLigne()) {
        this.messageCode.set('Sans connexion, ce code ne peut pas etre verifie sur cet appareil : reessayez au retour du reseau.');
        return;
      }
      c.prolongations.push({ code, minutes: null, envoye: false });
      this.messageCode.set(null);
      this.saisieCode.set(false);
      this.avertissement.set('Code envoye : le temps sera ajoute s\'il est valide.');
    }
    this.garder();
    this.synchroniser();
  }

  /** Copie exportee en fichier : le surveillant l'importe si l'appareil ne retrouve pas internet. */
  async exporter(): Promise<void> {
    const c = this.c;
    const h = c?.horsLigne;
    const eleveId = this.service.profil()?.id;
    if (!c || !h || !eleveId) {
      return;
    }
    const lot = this.lot();
    // Le fichier porte toute la copie : rien n'a peut-etre jamais ete envoye.
    const fichier = {
      examenId: h.examenId, eleveId, demarrage: { commenceeLe: h.commenceeLe, preuve: h.preuve, code: h.codeAcces },
      lot: { ...lot, reponses: Object.entries(c.reponses).map(([id, r]) => ({ questionId: Number(id), valeur: r.valeur, reponduLe: r.reponduLe })),
        prolongations: (c.prolongations ?? []).map((x) => x.code), recu: c.recu }
    };
    const nom = `copie-${c.passation.matricule}-${h.examenId}.nova.json`.replace(/[^\w.-]/g, '_');
    telecharger(new Blob([JSON.stringify(fichier)], { type: 'application/json' }), nom);
  }

  private surveillerBatterie(): void {
    const n = navigator as Navigator & { getBattery?: () => Promise<{ level: number; charging: boolean;
      addEventListener: (t: string, f: () => void) => void }> };
    n.getBattery?.().then((b) => {
      const lire = () => this.batterieFaible.set(!b.charging && b.level < 0.2 ? Math.round(b.level * 100) : null);
      lire();
      b.addEventListener('levelchange', lire);
      b.addEventListener('chargingchange', lire);
    }).catch(() => undefined);
  }

  private terminer(tardive: boolean): void {
    this.terminee.set({ tardive });
    this.service.effacerCopie(this.copieId);
    if (this.c) {
      void this.horsLigne.oublier(this.c.passation.examenId).catch(() => undefined);
    }
    this.arreterCamera();
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => undefined);
    }
  }

  retourEspace(): void {
    this.router.navigate(['/eleve/examens']);
  }

  // ------------------------------------------------------------ surveillance

  private incident(type: string, detail?: string): void {
    if (!this.c || !this.c.entree || this.terminee()) {
      return;
    }
    this.c.incidents.push({
      cle: `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`,
      type, survenuLe: new Date(Date.now() + this.c.decalage).toISOString(), detail, envoye: false
    });
    this.garder();
    this.prevoirSynchro();
  }

  /** Sortie de l'examen : notee, comptee, et sanctionnee selon les reglages au-dela de la limite. */
  private sortie(type: 'SORTIE_ECRAN' | 'SORTIE_PLEIN_ECRAN', detail: string): void {
    if (!this.c || !this.active || !this.p) {
      return;
    }
    this.incident(type, detail);
    if (this.p.type === 'ENTRAINEMENT') {
      return;
    }
    this.c.sorties++;
    const tolerees = this.p.sortiesTolerees;
    if (this.c.sorties > tolerees) {
      if (this.p.reactionSortie === 'VERROUILLER') {
        this.c.verrouillee = true;
      } else if (this.p.reactionSortie === 'SOUMETTRE') {
        this.remettre(true, 'Sorties de l\'examen au-dela de la limite');
      } else {
        this.avertissement.set(`Sortie n°${this.c.sorties} notee : vous avez depasse les ${tolerees} sorties tolerees.`);
      }
    } else {
      this.avertissement.set(`Attention : vous avez quitte l'examen (${this.c.sorties} sur ${tolerees} tolerees). Chaque sortie est notee.`);
    }
    this.garder();
    this.synchroniser();
  }

  @HostListener('document:visibilitychange')
  surVisibilite(): void {
    if (document.hidden) {
      if (!this.sortieEnCours) {
        this.sortieEnCours = true;
        this.sortie('SORTIE_ECRAN', 'Onglet ou application quittee');
      }
    } else if (this.sortieEnCours) {
      this.sortieEnCours = false;
      this.incident('RETOUR');
    }
  }

  @HostListener('window:blur')
  surPerteFocus(): void {
    // Une autre fenetre prend la main sans que l'onglet soit masque (fenetre flottante, autre ecran).
    setTimeout(() => {
      if (!document.hidden && !document.hasFocus() && !this.sortieEnCours) {
        this.sortieEnCours = true;
        this.sortie('SORTIE_ECRAN', 'Fenetre quittee');
      }
    }, 400);
  }

  @HostListener('window:focus')
  surFocus(): void {
    if (this.sortieEnCours && !document.hidden) {
      this.sortieEnCours = false;
      this.incident('RETOUR');
    }
  }

  @HostListener('document:fullscreenchange')
  surPleinEcran(): void {
    if (!this.p?.pleinEcran || !this.pleinEcranPossible) {
      return;
    }
    if (!document.fullscreenElement && this.active) {
      this.horsPleinEcran.set(true);
      this.sortie('SORTIE_PLEIN_ECRAN', 'Plein ecran quitte');
    } else if (document.fullscreenElement) {
      this.horsPleinEcran.set(false);
    }
  }

  @HostListener('document:copy', ['$event'])
  @HostListener('document:cut', ['$event'])
  surCopie(e: ClipboardEvent): void {
    if (this.p?.bloquerCopier && this.active) {
      e.preventDefault();
      this.incident('COPIER');
    }
  }

  @HostListener('document:paste', ['$event'])
  surCollage(e: ClipboardEvent): void {
    if (this.p?.bloquerCopier && this.active) {
      e.preventDefault();
      this.incident('COLLER');
      this.avertissement.set('Le copier-coller est desactive pendant l\'examen.');
    }
  }

  @HostListener('document:contextmenu', ['$event'])
  surClicDroit(e: MouseEvent): void {
    if (this.p?.bloquerCopier && this.active) {
      e.preventDefault();
      this.incident('CLIC_DROIT');
    }
  }

  @HostListener('document:keydown', ['$event'])
  surTouche(e: KeyboardEvent): void {
    if (!this.p?.bloquerCopier || !this.active) {
      return;
    }
    const k = e.key.toLowerCase();
    const ctrl = e.ctrlKey || e.metaKey;
    const interdit = (ctrl && ['c', 'v', 'x', 'a', 'p', 's', 'u'].includes(k)) || k === 'f12'
      || (ctrl && e.shiftKey && ['i', 'j', 'c'].includes(k));
    if (interdit) {
      e.preventDefault();
      if (Date.now() - this.dernierRaccourci > 3000) {
        this.dernierRaccourci = Date.now();
        this.incident(k === 'f12' || e.shiftKey ? 'OUTILS_DEVELOPPEUR' : 'RACCOURCI', e.key);
      }
    }
  }

  @HostListener('document:keyup', ['$event'])
  surToucheRelachee(e: KeyboardEvent): void {
    if (e.key === 'PrintScreen' && this.active) {
      this.incident('RACCOURCI', 'Impression ecran');
      navigator.clipboard?.writeText('').catch(() => undefined);
    }
  }

  @HostListener('window:beforeprint')
  surImpression(): void {
    if (this.active) {
      this.incident('IMPRESSION');
    }
  }

  @HostListener('window:online')
  surRetourReseau(): void {
    this.enLigne.set(true);
    this.incident('RETOUR_RESEAU');
    this.synchroniser();
  }

  @HostListener('window:offline')
  surPerteReseau(): void {
    this.enLigne.set(false);
    this.incident('PERTE_RESEAU');
  }

  @HostListener('window:beforeunload', ['$event'])
  surDepart(e: BeforeUnloadEvent): void {
    if (this.c?.entree && !this.terminee()) {
      e.preventDefault();
      e.returnValue = '';
    }
  }

  // ------------------------------------------------------------ minuterie et envoi

  private chaqueSeconde(): void {
    this.maintenant.set(Date.now());
    this.tic++;
    const c = this.c;
    const perf = performance.now();
    const date = Date.now();
    // Le plus grand des deux : une horloge reculee ne rend pas de temps, une mise en veille en compte.
    const ecart = Math.max(0, perf - this.dernierPerf, date - this.dernierDate);
    this.dernierPerf = perf;
    this.dernierDate = date;
    if (!c || this.terminee()) {
      return;
    }
    if (!c.remise) {
      c.ecouleMs = (c.ecouleMs ?? 0) + ecart;
    }
    if (c.entree && !c.remise && !c.verrouillee && this.restantMs() <= 0) {
      if (!this.codesPossibles()) {
        // Copie en ligne ordinaire : pas de code de prolongation, remise a la fin du temps.
        this.remettre(true, 'Temps ecoule');
        return;
      }
      if (this.graceJusqua() === null) {
        this.graceJusqua.set(Date.now() + GRACE_SECONDES * 1000);
        this.garder();
      } else if (this.graceRestante() <= 0) {
        this.remettre(true, 'Temps ecoule');
        return;
      }
    } else if (this.graceJusqua() !== null && this.restantMs() > 0) {
      this.graceJusqua.set(null);
    }
    // Temps limite de la question affichee (ecoule seulement quand l'eleve la voit).
    const q = this.question;
    if (q?.dureeSecondes && this.active && !document.hidden && !this.estClose(q)) {
      const k = String(q.id);
      c.tempsQuestions[k] = (c.tempsQuestions[k] ?? 0) + 1;
      if (c.tempsQuestions[k] >= q.dureeSecondes) {
        c.questionsCloses.push(q.id);
        this.incident('TEMPS_QUESTION_ECOULE', `Question ${q.numero}`);
        if (c.position < c.passation.questions.length - 1) {
          c.position++;
        }
      }
      if (this.tic % 5 === 0) {
        this.garder();
      }
    }
    if (this.tic % 5 === 0) {
      if (this.aEnvoyer()) {
        this.synchroniser();
      } else if (this.tic % 15 === 0 || (c.verrouillee && this.tic % 5 === 0)) {
        this.lireEtat();
      }
    }
  }

  private prevoirSynchro(): void {
    clearTimeout(this.synchroPrevue);
    this.synchroPrevue = setTimeout(() => this.synchroniser(), 1500);
  }

  /** Ce qui attend d'etre envoye, dans la forme du serveur. */
  private lot(): LotCopie {
    const c = this.c!;
    const remise = c.remise;
    return {
      reponses: Object.entries(c.reponses).filter(([, r]) => !r.envoyee)
        .map(([id, r]) => ({ questionId: Number(id), valeur: r.valeur, reponduLe: r.reponduLe })),
      incidents: c.incidents.filter((i) => !i.envoye).map(({ cle, type, survenuLe, detail }) => ({ cle, type, survenuLe, detail })),
      remettre: !!remise, auto: remise?.auto ?? false, motif: remise?.motif,
      prolongations: (c.prolongations ?? []).filter((x) => !x.envoye).map((x) => x.code),
      recu: remise ? c.recu : undefined
    };
  }

  /**
   * Copie commencee sans reseau : le serveur la cree avec l'heure reelle de depart, puis elle
   * passe sous son vrai numero et s'envoie comme les autres.
   */
  private annoncer(): void {
    const c = this.c;
    const h = c?.horsLigne;
    if (!c || !h || this.enSynchro || !this.service.jeton) {
      return;
    }
    this.enSynchro = true;
    this.service.demarrerHorsLigne(h.examenId, h.commenceeLe, h.preuve, h.codeAcces).subscribe({
      next: (p) => {
        this.enSynchro = false;
        this.enLigne.set(true);
        const ancien = this.copieId;
        this.copieId = p.copieId;
        c.passation.copieId = p.copieId;
        h.annoncee = true;
        this.service.renommerCopie(c, ancien);
        this.router.navigate(['/eleve/passation', p.copieId], { replaceUrl: true });
        this.synchroniser();
      },
      error: (e) => {
        this.enSynchro = false;
        if (e?.status === 0) {
          this.enLigne.set(false);
        } else if (e?.status === 401) {
          this.sessionExpiree.set(true);
        } else {
          this.erreur.set(e?.error?.message ?? 'Copie refusee par le serveur.');
        }
      }
    });
  }

  /** Photos et fichiers gardes sans reseau, envoyes avant le lot (le serveur exige une copie ouverte pour un fichier). */
  private async envoyerAttentes(): Promise<void> {
    const c = this.c;
    if (!c) {
      return;
    }
    for (const a of await this.horsLigne.attentes(c.passation.examenId)) {
      try {
        if (a.type === 'FICHIER' && a.questionId) {
          await firstValueFrom(this.service.deposerFichier(this.copieId, a.questionId, a.contenu, a.nom ?? 'fichier', a.le));
        } else {
          await firstValueFrom(this.service.envoyerPhoto(this.copieId, a.contenu, a.le));
        }
        await this.horsLigne.retirerAttente(a.id!);
      } catch (e) {
        // Seul un refus definitif (trop tard, trop lourd, type refuse) retire le fichier de l'appareil ;
        // session expiree, maintenance, panne : il reste et repartira.
        if (![400, 409, 413, 415, 422].includes((e as { status?: number })?.status ?? 0)) {
          throw e;
        }
        await this.horsLigne.retirerAttente(a.id!);
      }
    }
  }

  /** Envoie tout ce qui attend : reponses, incidents, codes, remise. */
  synchroniser(): void {
    const c = this.c;
    if (!c || this.enSynchro || !this.service.jeton || this.terminee()) {
      return;
    }
    if (this.copieId < 0) {
      this.envoiEnAttente.set(true);
      if (navigator.onLine) {
        this.annoncer();
      }
      return;
    }
    this.enSynchro = true;
    this.envoyerAttentes().then(() => {
      this.enSynchro = false;
      this.envoyerLot();
    }).catch(() => {
      this.enSynchro = false;
      this.enLigne.set(false);
      this.envoiEnAttente.set(true);
    });
  }

  private envoyerLot(): void {
    const c = this.c;
    if (!c || this.enSynchro || this.terminee() || !this.aEnvoyer()) {
      this.envoiEnAttente.set(!!c && this.aEnvoyer());
      return;
    }
    const lot = this.lot();
    const reponses = lot.reponses;
    const incidents = lot.incidents;
    const codes = lot.prolongations ?? [];
    const remise = c.remise;
    this.enSynchro = true;
    this.envoiEnAttente.set(true);
    this.service.synchroniser(this.copieId, lot).subscribe({
      next: (etat) => {
        this.enSynchro = false;
        this.enLigne.set(true);
        (c.prolongations ?? []).forEach((x) => {
          if (codes.includes(x.code)) {
            x.envoye = true;
          }
        });
        for (const r of reponses) {
          const locale = c.reponses[String(r.questionId)];
          if (locale && locale.reponduLe === r.reponduLe) {
            locale.envoyee = true;
          }
        }
        const envoyees = new Set(incidents.map((i) => i.cle));
        c.incidents.forEach((i) => {
          if (envoyees.has(i.cle)) {
            i.envoye = true;
          }
        });
        // Les incidents deja envoyes ne servent plus a rien sur l'appareil.
        c.incidents = c.incidents.filter((i) => !i.envoye);
        this.appliquer(etat, remise !== null);
        this.envoiEnAttente.set(this.aEnvoyer());
      },
      error: (e) => {
        this.enSynchro = false;
        if (e?.status === 401) {
          this.sessionExpiree.set(true);
        } else if (e?.status === 0) {
          this.enLigne.set(false);
        } else if (e?.status === 404 || e?.status === 409) {
          this.erreur.set(e?.error?.message ?? 'Copie refusee par le serveur.');
        }
      }
    });
  }

  private lireEtat(): void {
    if (!this.service.jeton || !this.enLigne() || this.copieId < 0) {
      return;
    }
    this.service.etat(this.copieId).subscribe({
      next: (etat) => this.appliquer(etat, false),
      error: (e) => {
        if (e?.status === 0) {
          this.enLigne.set(false);
        }
      }
    });
  }

  private appliquer(etat: EtatCopie, remiseEnvoyee: boolean): void {
    const c = this.c;
    if (!c) {
      return;
    }
    // Prolongations reconnues sur l'appareil mais pas encore envoyees : le serveur ne les compte pas encore.
    const enAttente = (c.prolongations ?? []).filter((x) => !x.envoye && x.minutes).reduce((t, x) => t + x.minutes!, 0);
    c.passation.finPrevue = new Date(new Date(etat.finPrevue).getTime() + enAttente * 60000).toISOString();
    c.decalage = new Date(etat.maintenant).getTime() - Date.now();
    c.sorties = Math.max(c.sorties, etat.sorties);
    if (etat.statut === 'REMISE') {
      this.garder();
      this.terminer(etat.remiseTardive);
      return;
    }
    if (remiseEnvoyee && c.remise && !c.remise.auto && etat.statut === 'VERROUILLEE') {
      // Remise refusee tant que la copie est bloquee : l'eleve attend le surveillant.
      c.remise = null;
    }
    if (!this.aEnvoyer() || etat.statut === 'VERROUILLEE') {
      c.verrouillee = etat.statut === 'VERROUILLEE';
    }
    if (etat.message) {
      this.avertissement.set(etat.message);
    }
    this.garder();
  }

  private garder(): void {
    if (this.c) {
      this.service.ecrireCopie(this.c);
    }
  }

  private chargerMedias(p: Passation): void {
    const h = this.c?.horsLigne;
    for (const q of p.questions) {
      if (!q.mediaNature || this.medias()[q.id]) {
        continue;
      }
      const enLigne = () => {
        if (this.service.jeton && p.copieId > 0) {
          this.service.media(p.copieId, q.id).subscribe({
            next: (blob) => this.medias.update((m) => ({ ...m, [q.id]: URL.createObjectURL(blob) }))
          });
        }
      };
      if (!h) {
        enLigne();
        continue;
      }
      // Sujet telecharge : le media vient de l'appareil, sans reseau.
      this.horsLigne.media(h.examenId, q.id, h.cle, q.mediaNature).then((blob) => {
        if (blob) {
          this.medias.update((m) => ({ ...m, [q.id]: URL.createObjectURL(blob) }));
        } else {
          enLigne();
        }
      }).catch(enLigne);
    }
  }

  /** Session expiree : la copie reste sur l'appareil, elle sera reprise apres la reconnexion. */
  reconnecter(): void {
    this.service.oublierSession();
    this.router.navigate(['/eleve'], { queryParams: { code: this.service.dernierCode } });
  }
}
