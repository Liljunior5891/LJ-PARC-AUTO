import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApportAgence, Apporteur, LigneFonds, SourceApport, SyntheseFonds } from '../models/agences';
import { parametres } from './parametres';

/** Le fond alloue aux comptes, les apports et ceux qui les font. */
@Injectable({ providedIn: 'root' })
export class FondsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  fonds(agenceId?: number | null): Observable<SyntheseFonds> {
    return this.http.get<SyntheseFonds>(`${this.base}/fonds`, { params: parametres({ agenceId }) });
  }

  fixerFond(compteId: number, fondAlloue: number | null): Observable<LigneFonds> {
    return this.http.put<LigneFonds>(`${this.base}/fonds/comptes/${compteId}`, { fondAlloue });
  }

  apporteurs(): Observable<Apporteur[]> {
    return this.http.get<Apporteur[]>(`${this.base}/fonds/apporteurs`);
  }

  enregistrerApporteur(id: number | null, r: { nom: string; telephone?: string; observations?: string; actif?: boolean }): Observable<Apporteur> {
    return id == null ? this.http.post<Apporteur>(`${this.base}/fonds/apporteurs`, r)
      : this.http.put<Apporteur>(`${this.base}/fonds/apporteurs/${id}`, r);
  }

  supprimerApporteur(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/fonds/apporteurs/${id}`);
  }

  apports(agenceId?: number | null): Observable<ApportAgence[]> {
    return this.http.get<ApportAgence[]>(`${this.base}/fonds/apports`, { params: parametres({ agenceId }) });
  }

  enregistrerApport(r: { agenceId: number; source: SourceApport; apporteurId?: number | null; montant: number; dateApport?: string;
                         compteId: number; compteSourceId?: number | null; observations?: string }): Observable<ApportAgence> {
    return this.http.post<ApportAgence>(`${this.base}/fonds/apports`, r);
  }

  annulerApport(id: number, motif: string): Observable<ApportAgence> {
    return this.http.post<ApportAgence>(`${this.base}/fonds/apports/${id}/annulation`, { motif });
  }
}
