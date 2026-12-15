import { HttpBackend, HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { EtatCopie, ExamenEleve, OuvertureSession, Passation, PeriodeEleve, ProfilEleve, ResultatEleve, TableauEleve } from '../models/examen';

const CLE_JETON = 'nova.eleve.jeton';
const CLE_PROFIL = 'nova.eleve.profil';
const CLE_CODE = 'nova.eleve.code';
const PREFIXE_COPIE = 'nova.eleve.copie.';
/** Images des choix, gardees a part : ecrites une fois, pas a chaque reponse. */
const PREFIXE_IMAGES = 'nova.eleve.images.';

/** Reponse gardee sur l'appareil, envoyee des que possible. */
export interface ReponseLocale {
  valeur: unknown;
  reponduLe: string;
  envoyee: boolean;
}

export interface IncidentLocal {
  cle: string;
  type: string;
  survenuLe: string;
  detail?: string;
  envoye: boolean;
}

/**
 * Copie gardee sur l'appareil pendant la passation : de quoi continuer apres une
 * coupure de reseau ou un rechargement de la page, et tout ce qui reste a envoyer.
 */
export interface CopieLocale {
  passation: Passation;
  /** Ecart entre l'horloge du serveur et celle de l'appareil (ms), mesure au chargement. */
  decalage: number;
  reponses: Record<string, ReponseLocale>;
  incidents: IncidentLocal[];
  sorties: number;
  position: number;
  /** Secondes passees sur chaque question limitee dans le temps. */
  tempsQuestions: Record<string, number>;
  /** Questions dont le temps est ecoule : plus modifiables. */
  questionsCloses: number[];
  verrouillee: boolean;
  remise: { auto: boolean; motif?: string } | null;
  entree: boolean;
  /** Copie commencee avec le sujet telecharge (code de depart), peut-etre sans reseau. */
  horsLigne?: {
    examenId: number;
    /** Heure de depart (horloge du serveur estimee). */
    commenceeLe: string;
    /** Cle du sujet (medias) et secret de l'eleve (signatures), tires du sujet dechiffre. */
    cle: string;
    secret: string;
    preuve: string;
    /** De quoi reconnaitre les codes de prolongation sans reseau. */
    sel: string;
    iterations: number;
    empreintes: { minutes: number; empreinte: string }[];
    /** Le serveur connait la copie (demarrage annonce). */
    annoncee: boolean;
    /** Code d'acces de l'examen saisi au depart (verifie aussi par le serveur). */
    codeAcces?: string;
  };
  /** Codes de prolongation saisis : minutes rendues (nul = a verifier par le serveur). */
  prolongations?: { code: string; minutes: number | null; envoye: boolean }[];
  /** Temps passe dans l'examen mesure sur l'appareil (ms) : l'heure du telephone ne peut pas le reduire. */
  ecouleMs?: number;
  /** Recu de remise affiche a l'eleve. */
  recu?: string;
}

/** Lot envoye au serveur : reponses, incidents, remise, codes de prolongation et recu. */
export interface LotCopie {
  reponses: { questionId: number; valeur: unknown; reponduLe: string }[];
  incidents: { cle: string; type: string; survenuLe: string; detail?: string }[];
  remettre: boolean;
  auto: boolean;
  motif?: string;
  prolongations?: string[];
  recu?: string;
}

/**
 * Espace eleve de Nova Examen. Ses appels ne passent pas par les intercepteurs
 * de l'application (jeton des comptes, deconnexion sur 401) : l'eleve a sa propre
 * session, portee par l'en-tete X-Jeton-Eleve.
 */
@Injectable({ providedIn: 'root' })
export class EspaceEleveService {
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = `${environment.apiUrl}/public/examen`;

  readonly profil = signal<ProfilEleve | null>(this.lireProfil());

  get jeton(): string | null {
    return localStorage.getItem(CLE_JETON);
  }

  get dernierCode(): string {
    return localStorage.getItem(CLE_CODE) ?? '';
  }

  private entetes(): { headers: HttpHeaders } {
    return { headers: new HttpHeaders({ 'X-Jeton-Eleve': this.jeton ?? '' }) };
  }

  // ------------------------------------------------------------ session

  urlLogo(code: string): string {
    return `${this.base}/etablissements/${encodeURIComponent(code)}/logo`;
  }

  etablissement(code: string): Observable<{ code: string; nom: string }> {
    return this.http.get<{ code: string; nom: string }>(`${this.base}/etablissements/${encodeURIComponent(code.trim())}`);
  }

  connecter(code: string, matricule: string, motDePasse: string): Observable<OuvertureSession> {
    return this.http.post<OuvertureSession>(`${this.base}/etablissements/${encodeURIComponent(code.trim())}/connexion`,
      { matricule, motDePasse }).pipe(tap((o) => {
      localStorage.setItem(CLE_JETON, o.jeton);
      localStorage.setItem(CLE_CODE, code.trim().toUpperCase());
      this.memoriser(o.eleve);
    }));
  }

  moi(): Observable<ProfilEleve> {
    return this.http.get<ProfilEleve>(`${this.base}/eleve/moi`, this.entetes()).pipe(tap((p) => this.memoriser(p)));
  }

  changerMotDePasse(actuel: string, nouveau: string): Observable<ProfilEleve> {
    return this.http.post<ProfilEleve>(`${this.base}/eleve/mot-de-passe`, { actuel, nouveau }, this.entetes())
      .pipe(tap((p) => this.memoriser(p)));
  }

  deconnecter(): void {
    if (this.jeton) {
      this.http.post(`${this.base}/eleve/deconnexion`, {}, this.entetes()).subscribe({ error: () => undefined });
    }
    this.oublierSession();
  }

  oublierSession(): void {
    localStorage.removeItem(CLE_JETON);
    localStorage.removeItem(CLE_PROFIL);
    this.profil.set(null);
  }

  private memoriser(p: ProfilEleve): void {
    localStorage.setItem(CLE_PROFIL, JSON.stringify(p));
    this.profil.set(p);
  }

  private lireProfil(): ProfilEleve | null {
    try {
      return JSON.parse(localStorage.getItem(CLE_PROFIL) ?? 'null');
    } catch {
      return null;
    }
  }

  // ------------------------------------------------------------ examens

  examens(): Observable<ExamenEleve[]> {
    return this.http.get<ExamenEleve[]>(`${this.base}/eleve/examens`, this.entetes());
  }

  commencer(examenId: number, code: string | null, codeSalle: string | null = null, reprendre = false): Observable<Passation> {
    return this.http.post<Passation>(`${this.base}/eleve/examens/${examenId}/commencer`, { code, codeSalle, reprendre }, this.entetes());
  }

  reprendre(copieId: number): Observable<Passation> {
    return this.http.get<Passation>(`${this.base}/eleve/copies/${copieId}`, this.entetes());
  }

  demarrerHorsLigne(examenId: number, commenceeLe: string, preuve: string, code?: string): Observable<Passation> {
    return this.http.post<Passation>(`${this.base}/eleve/examens/${examenId}/demarrage-hors-ligne`, { commenceeLe, preuve, code },
      this.entetes());
  }

  synchroniser(copieId: number, lot: LotCopie): Observable<EtatCopie> {
    return this.http.post<EtatCopie>(`${this.base}/eleve/copies/${copieId}/synchronisation`, lot, this.entetes());
  }

  etat(copieId: number): Observable<EtatCopie> {
    return this.http.get<EtatCopie>(`${this.base}/eleve/copies/${copieId}/etat`, this.entetes());
  }

  /** reponduLe : heure du choix du fichier, s'il a attendu le retour du reseau. */
  deposerFichier(copieId: number, questionId: number, fichier: Blob, nom: string, reponduLe?: string): Observable<EtatCopie> {
    const donnees = new FormData();
    donnees.append('fichier', fichier, nom);
    const params: Record<string, string> = reponduLe ? { reponduLe } : {};
    return this.http.post<EtatCopie>(`${this.base}/eleve/copies/${copieId}/questions/${questionId}/fichier`, donnees,
      { ...this.entetes(), params });
  }

  /** priseLe : heure de la photo, si elle a attendu le retour du reseau. */
  envoyerPhoto(copieId: number, photo: Blob, priseLe?: string): Observable<void> {
    const donnees = new FormData();
    donnees.append('photo', photo, 'photo.jpg');
    const params: Record<string, string> = priseLe ? { priseLe } : {};
    return this.http.post<void>(`${this.base}/eleve/copies/${copieId}/photos`, donnees, { ...this.entetes(), params });
  }

  resultat(copieId: number): Observable<ResultatEleve> {
    return this.http.get<ResultatEleve>(`${this.base}/eleve/copies/${copieId}/resultat`, this.entetes());
  }

  bulletins(): Observable<PeriodeEleve[]> {
    return this.http.get<PeriodeEleve[]>(`${this.base}/eleve/bulletins`, this.entetes());
  }

  bulletinPdf(periodeId: number | null): Observable<Blob> {
    const params: Record<string, string> = periodeId ? { periodeId: String(periodeId) } : {};
    return this.http.get(`${this.base}/eleve/bulletins/pdf`, { ...this.entetes(), params, responseType: 'blob' });
  }

  tableauDeBord(): Observable<TableauEleve> {
    return this.http.get<TableauEleve>(`${this.base}/eleve/tableau-de-bord`, this.entetes());
  }

  copiePdf(copieId: number): Observable<Blob> {
    return this.http.get(`${this.base}/eleve/copies/${copieId}/pdf`, { ...this.entetes(), responseType: 'blob' });
  }

  certificatPdf(copieId: number): Observable<Blob> {
    return this.http.get(`${this.base}/eleve/copies/${copieId}/certificat`, { ...this.entetes(), responseType: 'blob' });
  }

  media(copieId: number, questionId: number): Observable<Blob> {
    return this.http.get(`${this.base}/eleve/copies/${copieId}/questions/${questionId}/media`,
      { ...this.entetes(), responseType: 'blob' });
  }

  // ------------------------------------------------------------ copie gardee sur l'appareil

  lireCopie(copieId: number): CopieLocale | null {
    try {
      const c: CopieLocale | null = JSON.parse(localStorage.getItem(PREFIXE_COPIE + copieId) ?? 'null');
      const images: Record<string, string> = JSON.parse(localStorage.getItem(PREFIXE_IMAGES + copieId) ?? '{}');
      // Reprise sans reseau : les images des choix reviennent de l'appareil.
      c?.passation.questions.forEach((q) => q.contenu.choix?.forEach((ch) => {
        ch.image ??= images[q.id + ':' + ch.id];
      }));
      return c;
    } catch {
      return null;
    }
  }

  ecrireCopie(c: CopieLocale): void {
    const id = c.passation.copieId;
    try {
      // La copie est reecrite a chaque reponse : ses images n'y sont pas, elles ont leur propre cle.
      localStorage.setItem(PREFIXE_COPIE + id,
        JSON.stringify(c, (cle, v) => (cle === 'image' && typeof v === 'string' ? undefined : v)));
    } catch {
      // Stockage plein : on continue en memoire, l'envoi au serveur reste la sauvegarde principale.
    }
    if (localStorage.getItem(PREFIXE_IMAGES + id) === null) {
      const images: Record<string, string> = {};
      c.passation.questions.forEach((q) => q.contenu.choix?.forEach((ch) => {
        if (ch.image) {
          images[q.id + ':' + ch.id] = ch.image;
        }
      }));
      try {
        localStorage.setItem(PREFIXE_IMAGES + id, JSON.stringify(images));
      } catch {
        // Trop d'images pour l'appareil : elles seront relues au serveur a la reprise (reseau necessaire).
      }
    }
  }

  /** Copie hors ligne enfin connue du serveur : elle passe sous son vrai numero. */
  renommerCopie(c: CopieLocale, ancien: number): void {
    const images = localStorage.getItem(PREFIXE_IMAGES + ancien);
    this.effacerCopie(ancien);
    if (images !== null) {
      try {
        localStorage.setItem(PREFIXE_IMAGES + c.passation.copieId, images);
      } catch {
        // Images relues au serveur si besoin.
      }
    }
    this.ecrireCopie(c);
  }

  effacerCopie(copieId: number): void {
    localStorage.removeItem(PREFIXE_COPIE + copieId);
    localStorage.removeItem(PREFIXE_IMAGES + copieId);
  }

  /** Copies commencees sur cet appareil et pas encore remises au serveur. */
  copiesEnCours(): number[] {
    const ids: number[] = [];
    for (let i = 0; i < localStorage.length; i++) {
      const cle = localStorage.key(i);
      if (cle?.startsWith(PREFIXE_COPIE)) {
        ids.push(Number(cle.substring(PREFIXE_COPIE.length)));
      }
    }
    return ids;
  }
}
