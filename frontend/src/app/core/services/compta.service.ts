import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AffectationCompte, Bilan, CompteComptable, CompteDuLivre, Ecriture, EcritureRequete, EtatCompta, LigneBalance, LigneEtat,
  MoisCompta, MouvementRapprochement, ReglagesCompta, SoldeCompte, Tva
} from '../models/compta';
import { FichierRecu } from './rapport.service';

type Filtres = Record<string, string | null | undefined>;

/** Comptabilite : plan, ecritures, etats, TVA, cloture, rapprochement et exports. */
@Injectable({ providedIn: 'root' })
export class ComptaService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/compta`;

  private params(f: Filtres): HttpParams {
    let p = new HttpParams();
    for (const [k, v] of Object.entries(f)) {
      if (v) {
        p = p.set(k, v);
      }
    }
    return p;
  }

  reglages(): Observable<ReglagesCompta> {
    return this.http.get<ReglagesCompta>(`${this.base}/reglages`);
  }

  modifierReglages(r: ReglagesCompta): Observable<ReglagesCompta> {
    return this.http.put<ReglagesCompta>(`${this.base}/reglages`, r);
  }

  plan(): Observable<CompteComptable[]> {
    return this.http.get<CompteComptable[]>(`${this.base}/comptes`);
  }

  creerCompte(r: { numero: string; libelle: string; actif: boolean }): Observable<CompteComptable> {
    return this.http.post<CompteComptable>(`${this.base}/comptes`, r);
  }

  modifierCompte(id: number, r: { numero: string; libelle: string; actif: boolean }): Observable<CompteComptable> {
    return this.http.put<CompteComptable>(`${this.base}/comptes/${id}`, r);
  }

  affectations(): Observable<AffectationCompte[]> {
    return this.http.get<AffectationCompte[]>(`${this.base}/affectations`);
  }

  affecter(cle: string, compte: string): Observable<void> {
    return this.http.put<void>(`${this.base}/affectations`, { cle, compte });
  }

  ecritures(f: Filtres): Observable<Ecriture[]> {
    return this.http.get<Ecriture[]>(`${this.base}/ecritures`, { params: this.params(f) });
  }

  saisir(r: EcritureRequete): Observable<Ecriture> {
    return this.http.post<Ecriture>(`${this.base}/ecritures`, r);
  }

  extourner(id: number, date: string): Observable<Ecriture> {
    return this.http.post<Ecriture>(`${this.base}/ecritures/${id}/extourner`, { date });
  }

  rattraper(du: string, au: string): Observable<{ nombre: number }> {
    return this.http.post<{ nombre: number }>(`${this.base}/rattraper`, { du, au });
  }

  grandLivre(f: Filtres): Observable<CompteDuLivre[]> {
    return this.http.get<CompteDuLivre[]>(`${this.base}/grand-livre`, { params: this.params(f) });
  }

  balance(f: Filtres): Observable<LigneBalance[]> {
    return this.http.get<LigneBalance[]>(`${this.base}/balance`, { params: this.params(f) });
  }

  resultat(f: Filtres): Observable<LigneEtat[]> {
    return this.http.get<LigneEtat[]>(`${this.base}/resultat`, { params: this.params(f) });
  }

  bilan(au: string): Observable<Bilan> {
    return this.http.get<Bilan>(`${this.base}/bilan`, { params: this.params({ au }) });
  }

  tva(mois: string): Observable<Tva> {
    return this.http.get<Tva>(`${this.base}/tva`, { params: this.params({ mois }) });
  }

  mois(): Observable<MoisCompta[]> {
    return this.http.get<MoisCompta[]>(`${this.base}/mois`);
  }

  cloturer(mois: string): Observable<void> {
    return this.http.post<void>(`${this.base}/mois/${mois}/cloture`, null);
  }

  rouvrir(mois: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/mois/${mois}/cloture`);
  }

  rapprochement(f: Filtres): Observable<MouvementRapprochement[]> {
    return this.http.get<MouvementRapprochement[]>(`${this.base}/rapprochement`, { params: this.params(f) });
  }

  solde(compte: string, au: string): Observable<SoldeCompte> {
    return this.http.get<SoldeCompte>(`${this.base}/rapprochement/solde`, { params: this.params({ compte, au }) });
  }

  pointer(lignes: number[], date: string | null): Observable<{ nombre: number }> {
    return this.http.post<{ nombre: number }>(`${this.base}/rapprochement`, { lignes, date });
  }

  exporter(etat: EtatCompta, format: 'xlsx' | 'pdf', f: Filtres): Observable<FichierRecu> {
    return this.http.get(`${this.base}/export/${etat}`, {
      params: this.params({ ...f, format }), responseType: 'blob', observe: 'response'
    }).pipe(map((r) => {
      const entete = r.headers.get('Content-Disposition') ?? '';
      const nom = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(entete)?.[1] ?? `compta-${etat}.${format}`;
      return { nom: decodeURIComponent(nom), contenu: r.body ?? new Blob() };
    }));
  }
}
