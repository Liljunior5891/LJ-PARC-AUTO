import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  ApercuCompte,
  DetailCompte,
  FinanceurAssistant,
  FormulaireCompte,
  FormulaireVersement,
  MonCompteFinance,
  ResumeCompte,
  RetraitCompte,
  SourceVersement,
  TypeEcritureManuelle,
  TypeRetrait
} from '../models/comptes-speciaux';

/** Comptes speciaux des produits finances par des associes. */
@Injectable({ providedIn: 'root' })
export class ComptesSpeciauxService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/pdv/comptes-speciaux`;

  lister(): Observable<ResumeCompte[]> {
    return this.http.get<ResumeCompte[]>(this.base);
  }

  detail(id: number): Observable<DetailCompte> {
    return this.http.get<DetailCompte>(`${this.base}/${id}`);
  }

  formulaire(compteId: number | null): Observable<FormulaireCompte> {
    const params = compteId ? new HttpParams().set('compteId', compteId) : new HttpParams();
    return this.http.get<FormulaireCompte>(`${this.base}/formulaire`, { params });
  }

  creer(nom: string, note: string | null): Observable<ResumeCompte> {
    return this.http.post<ResumeCompte>(this.base, { nom, note });
  }

  modifier(id: number, nom: string, note: string | null): Observable<ResumeCompte> {
    return this.http.put<ResumeCompte>(`${this.base}/${id}`, { nom, note });
  }

  perimetre(id: number, articleIds: number[], categorieIds: number[]): Observable<DetailCompte> {
    return this.http.put<DetailCompte>(`${this.base}/${id}/perimetre`, { articleIds, categorieIds });
  }

  financeurs(id: number, financeurs: FinanceurAssistant[], marges: boolean): Observable<DetailCompte> {
    return this.http.put<DetailCompte>(`${this.base}/${id}/financeurs`, { financeurs, marges });
  }

  apercu(articleIds: number[], categorieIds: number[]): Observable<ApercuCompte> {
    return this.http.get<ApercuCompte>(`${this.base}/apercu`, {
      params: { articleIds: articleIds.join(','), categorieIds: categorieIds.join(',') }
    });
  }

  assistant(demande: { nom: string | null; articleIds: number[]; categorieIds: number[]; financeurs: FinanceurAssistant[];
    marges: boolean; apportsStock: { associeId: number | null; montant: number }[] }): Observable<DetailCompte> {
    return this.http.post<DetailCompte>(`${this.base}/assistant`, demande);
  }


  ecrire(id: number, type: TypeEcritureManuelle, associeId: number | null, montant: number,
         libelle: string | null): Observable<DetailCompte> {
    return this.http.post<DetailCompte>(`${this.base}/${id}/ecritures`, { type, associeId, montant, libelle });
  }

  annulerEcriture(id: number, ecritureId: number, motif: string): Observable<DetailCompte> {
    return this.http.post<DetailCompte>(`${this.base}/${id}/ecritures/${ecritureId}/annulation`, { motif });
  }

  demanderRetrait(id: number, associeId: number, type: TypeRetrait, montant: number | null,
                  motif: string | null): Observable<RetraitCompte> {
    return this.http.post<RetraitCompte>(`${this.base}/${id}/retraits`, { associeId, type, montant, motif });
  }

  formulaireVersement(): Observable<FormulaireVersement> {
    return this.http.get<FormulaireVersement>(`${this.base}/retraits/formulaire`);
  }

  validerRetrait(retraitId: number, versement: { source: SourceVersement; coffreId: number | null; banque: string | null;
    reference: string; dateVersement: string }): Observable<RetraitCompte> {
    return this.http.post<RetraitCompte>(`${this.base}/retraits/${retraitId}/validation`, versement);
  }

  refuserRetrait(retraitId: number, motif: string): Observable<RetraitCompte> {
    return this.http.post<RetraitCompte>(`${this.base}/retraits/${retraitId}/refus`, { motif });
  }

  annulerRetrait(retraitId: number, motif: string): Observable<RetraitCompte> {
    return this.http.post<RetraitCompte>(`${this.base}/retraits/${retraitId}/annulation`, { motif });
  }

  activer(id: number, actif: boolean): Observable<ResumeCompte> {
    return this.http.post<ResumeCompte>(`${this.base}/${id}/activation`, {}, { params: new HttpParams().set('actif', actif) });
  }

  // ------------------------------------------------------------ espace de l'associe

  mesComptes(debut: string, fin: string): Observable<MonCompteFinance[]> {
    return this.http.get<MonCompteFinance[]>(`${environment.apiUrl}/pdv/mes-produits-finances`, { params: { debut, fin } });
  }

  demanderMonRetrait(id: number, type: TypeRetrait, montant: number | null, motif: string | null): Observable<RetraitCompte> {
    return this.http.post<RetraitCompte>(`${environment.apiUrl}/pdv/mes-produits-finances/${id}/retraits`, { type, montant, motif });
  }

  annulerMaDemande(retraitId: number, motif: string): Observable<RetraitCompte> {
    return this.http.post<RetraitCompte>(`${environment.apiUrl}/pdv/mes-produits-finances/retraits/${retraitId}/annulation`, { motif });
  }
}
