import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';

export interface CompteEntreprise {
  id: number;
  email: string;
  nom: string;
  prenom?: string | null;
  nomComplet: string;
  telephone?: string | null;
  actif: boolean;
  roles: string[];
  rolesLibelles: string[];
  entrepriseId: number;
  entrepriseNom: string;
  entrepriseStatut: string;
  motDePasseAChanger: boolean;
  deuxFacteurs: boolean;
  creeLe?: string | null;
  derniereConnexion?: string | null;
}

/** Comptes de toutes les entreprises, geres par le super-administrateur. */
@Injectable({ providedIn: 'root' })
export class UtilisateursPlateformeService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/plateforme/utilisateurs`;

  liste(page: number, recherche: string, entrepriseId: number | null, actif: string): Observable<Page<CompteEntreprise>> {
    let params = new HttpParams().set('page', page).set('taille', 50);
    if (recherche) params = params.set('q', recherche);
    if (entrepriseId != null) params = params.set('entrepriseId', entrepriseId);
    if (actif) params = params.set('actif', actif);
    return this.http.get<Page<CompteEntreprise>>(this.base, { params });
  }

  modifier(id: number, fiche: { email: string; nom: string; prenom: string; telephone: string }): Observable<void> {
    return this.http.put<void>(`${this.base}/${id}`, fiche);
  }

  /** Vide : le serveur en cree un et le rend. */
  changerMotDePasse(id: number, motDePasse: string): Observable<{ motDePasse: string }> {
    return this.http.put<{ motDePasse: string }>(`${this.base}/${id}/mot-de-passe`, { motDePasse });
  }

  activer(id: number, actif: boolean): Observable<void> {
    return this.http.patch<void>(`${this.base}/${id}/activation`, { actif });
  }

  deconnecter(id: number): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/deconnexion`, {});
  }

  retirerDeuxFacteurs(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}/deux-facteurs`);
  }
}
