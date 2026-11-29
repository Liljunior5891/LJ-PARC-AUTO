import { HttpBackend, HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { EtatCopie, ExamenEleve, OuvertureSession, Passation, PeriodeEleve, ProfilEleve, ResultatEleve } from '../models/examen';

const CLE_JETON = 'nova.eleve.jeton';
const CLE_PROFIL = 'nova.eleve.profil';
const CLE_CODE = 'nova.eleve.code';
const PREFIXE_COPIE = 'nova.eleve.copie.';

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

  commencer(examenId: number, code: string | null, codeSalle: string | null = null): Observable<Passation> {
    return this.http.post<Passation>(`${this.base}/eleve/examens/${examenId}/commencer`, { code, codeSalle }, this.entetes());
  }

  reprendre(copieId: number): Observable<Passation> {
    return this.http.get<Passation>(`${this.base}/eleve/copies/${copieId}`, this.entetes());
  }

  synchroniser(copieId: number, lot: {
    reponses: { questionId: number; valeur: unknown; reponduLe: string }[];
    incidents: { cle: string; type: string; survenuLe: string; detail?: string }[];
    remettre: boolean; auto: boolean; motif?: string;
  }): Observable<EtatCopie> {
    return this.http.post<EtatCopie>(`${this.base}/eleve/copies/${copieId}/synchronisation`, lot, this.entetes());
  }

  etat(copieId: number): Observable<EtatCopie> {
    return this.http.get<EtatCopie>(`${this.base}/eleve/copies/${copieId}/etat`, this.entetes());
  }

  deposerFichier(copieId: number, questionId: number, fichier: File): Observable<EtatCopie> {
    const donnees = new FormData();
    donnees.append('fichier', fichier);
    return this.http.post<EtatCopie>(`${this.base}/eleve/copies/${copieId}/questions/${questionId}/fichier`, donnees,
      this.entetes());
  }

  envoyerPhoto(copieId: number, photo: Blob): Observable<void> {
    const donnees = new FormData();
    donnees.append('photo', photo, 'photo.jpg');
    return this.http.post<void>(`${this.base}/eleve/copies/${copieId}/photos`, donnees, this.entetes());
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
      return JSON.parse(localStorage.getItem(PREFIXE_COPIE + copieId) ?? 'null');
    } catch {
      return null;
    }
  }

  ecrireCopie(c: CopieLocale): void {
    try {
      localStorage.setItem(PREFIXE_COPIE + c.passation.copieId, JSON.stringify(c));
    } catch {
      // Stockage plein : on continue en memoire, l'envoi au serveur reste la sauvegarde principale.
    }
  }

  effacerCopie(copieId: number): void {
    localStorage.removeItem(PREFIXE_COPIE + copieId);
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
