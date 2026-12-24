import { HttpBackend, HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { BulletinEcole, PaiementEnLigne, PaiementScolarite, ProfilParent, SuiviEnfant } from '../models/ecole';

export interface PagePreinscription {
  code: string;
  nom: string;
  adresse: string | null;
  telephone: string | null;
  logo: boolean;
  classes: { id: number; nom: string; annee: string }[];
}

const CLE_JETON = 'nova.parent.jeton';
const CLE_CODE = 'nova.parent.code';

/**
 * Espace parent du module Ecole, hors des intercepteurs de l'application : le
 * parent a sa propre session, portee par l'en-tete X-Jeton-Parent.
 */
@Injectable({ providedIn: 'root' })
export class EspaceParentService {
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = `${environment.apiUrl}/public/ecole`;

  get jeton(): string | null {
    return localStorage.getItem(CLE_JETON);
  }

  get dernierCode(): string {
    return localStorage.getItem(CLE_CODE) ?? '';
  }

  private entetes(): { headers: HttpHeaders } {
    return { headers: new HttpHeaders({ 'X-Jeton-Parent': this.jeton ?? '' }) };
  }

  etablissement(code: string): Observable<{ code: string; nom: string }> {
    return this.http.get<{ code: string; nom: string }>(`${this.base}/etablissements/${encodeURIComponent(code.trim())}`);
  }

  preinscription(code: string): Observable<PagePreinscription> {
    return this.http.get<PagePreinscription>(`${this.base}/etablissements/${encodeURIComponent(code)}/preinscription`);
  }

  deposerPreinscription(code: string, demande: unknown, pieces: File[]): Observable<{ numero: string; etablissement: string }> {
    const corps = new FormData();
    corps.append('demande', new Blob([JSON.stringify(demande)], { type: 'application/json' }));
    pieces.forEach((p) => corps.append('pieces', p, p.name));
    return this.http.post<{ numero: string; etablissement: string }>(`${this.base}/etablissements/${encodeURIComponent(code)}/preinscription`, corps);
  }

  connecter(code: string, telephone: string, motDePasse: string): Observable<{ jeton: string; parent: ProfilParent }> {
    return this.http.post<{ jeton: string; parent: ProfilParent }>(`${this.base}/etablissements/${encodeURIComponent(code.trim())}/connexion`,
      { telephone, motDePasse }).pipe(tap((o) => {
      localStorage.setItem(CLE_JETON, o.jeton);
      localStorage.setItem(CLE_CODE, code.trim().toUpperCase());
    }));
  }

  moi(): Observable<ProfilParent> {
    return this.http.get<ProfilParent>(`${this.base}/parent/moi`, this.entetes());
  }

  changerMotDePasse(actuel: string, nouveau: string): Observable<ProfilParent> {
    return this.http.post<ProfilParent>(`${this.base}/parent/mot-de-passe`, { actuel, nouveau }, this.entetes());
  }

  deconnecter(): void {
    this.http.post(`${this.base}/parent/deconnexion`, null, this.entetes()).subscribe({ error: () => undefined });
    this.oublier();
  }

  oublier(): void {
    localStorage.removeItem(CLE_JETON);
  }

  suivi(eleveId: number): Observable<SuiviEnfant> {
    return this.http.get<SuiviEnfant>(`${this.base}/parent/enfants/${eleveId}`, this.entetes());
  }

  bulletin(eleveId: number, periodeId: number): Observable<BulletinEcole> {
    return this.http.get<BulletinEcole>(`${this.base}/parent/enfants/${eleveId}/bulletins/${periodeId}`, this.entetes());
  }

  payer(eleveId: number, r: { inscriptionId: number; montant: number; reseau: string; telephone: string }): Observable<PaiementEnLigne> {
    return this.http.post<PaiementEnLigne>(`${this.base}/parent/enfants/${eleveId}/paiement-en-ligne`, r, this.entetes());
  }

  suivrePaiement(identifiant: string): Observable<PaiementEnLigne> {
    return this.http.get<PaiementEnLigne>(`${this.base}/parent/paiements-en-ligne/${identifiant}`, this.entetes());
  }

  paiements(eleveId: number): Observable<PaiementScolarite[]> {
    return this.http.get<PaiementScolarite[]>(`${this.base}/parent/enfants/${eleveId}/paiements`, this.entetes());
  }
}
