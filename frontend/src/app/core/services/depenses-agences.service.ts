import { HttpClient, HttpContext } from '@angular/common/http';
import { SANS_SUIVI } from '../operation/operation.interceptor';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { AgencesHorsLigneService, avecCleOperation } from './agences-hors-ligne.service';
import {
  CategorieDepense,
  ChargeRecurrente,
  DepenseAgence,
  PetiteCaisseAgence,
  ResumeDepenses,
  SyntheseDepenses
} from '../models/agences';
import { parametres } from './parametres';

/** Les depenses des agences, leur validation, leurs categories et leurs charges de chaque mois. */
@Injectable({ providedIn: 'root' })
export class DepensesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;
  /** Copies locales des lectures utiles a la saisie hors ligne. */
  private readonly horsLigne = inject(AgencesHorsLigneService);

  categoriesDepense(): Observable<CategorieDepense[]> {
    return this.horsLigne.avecCopie('categories-depense', this.http.get<CategorieDepense[]>(`${this.base}/depenses/categories`));
  }

  enregistrerCategorieDepense(id: number | null, r: { nom: string; actif?: boolean }): Observable<CategorieDepense> {
    return id == null ? this.http.post<CategorieDepense>(`${this.base}/depenses/categories`, r)
      : this.http.put<CategorieDepense>(`${this.base}/depenses/categories/${id}`, r);
  }

  depenses(f: { agenceId?: number | null; du?: string; au?: string; categorieId?: number | null; statut?: string; q?: string },
           page: number): Observable<Page<DepenseAgence>> {
    return this.http.get<Page<DepenseAgence>>(`${this.base}/depenses`, { params: parametres(f).set('page', page).set('size', 30) });
  }

  resumeDepenses(f: { agenceId?: number | null; du?: string; au?: string; categorieId?: number | null; statut?: string; q?: string }):
    Observable<ResumeDepenses> {
    return this.http.get<ResumeDepenses>(`${this.base}/depenses/resume`, { params: parametres(f) });
  }

  syntheseDepenses(agenceId: number | null, mois?: string): Observable<SyntheseDepenses> {
    return this.http.get<SyntheseDepenses>(`${this.base}/depenses/synthese`, { params: parametres({ agenceId, mois }) });
  }

  creerDepense(r: { agenceId: number; categorieId: number; libelle: string; montant: number; compteId?: number | null;
                    beneficiaire?: string; reference?: string; observations?: string; recurrenteId?: number | null;
                    periode?: string }, cle?: string): Observable<DepenseAgence> {
    return this.http.post<DepenseAgence>(`${this.base}/depenses`, r, avecCleOperation(cle));
  }

  petiteCaisse(agenceId: number): Observable<PetiteCaisseAgence | null> {
    return this.http.get<PetiteCaisseAgence | null>(`${this.base}/depenses/petite-caisse`, { params: { agenceId } });
  }

  depensesAValider(agenceId: number | null): Observable<DepenseAgence[]> {
    return this.http.get<DepenseAgence[]>(`${this.base}/depenses/a-valider`, { params: parametres({ agenceId }) });
  }

  validerDepense(id: number): Observable<DepenseAgence> {
    return this.http.post<DepenseAgence>(`${this.base}/depenses/${id}/validation`, {});
  }

  refuserDepense(id: number, motif: string): Observable<DepenseAgence> {
    return this.http.post<DepenseAgence>(`${this.base}/depenses/${id}/refus`, { motif });
  }

  annulerDepense(id: number, motif: string): Observable<DepenseAgence> {
    return this.http.post<DepenseAgence>(`${this.base}/depenses/${id}/annulation`, { motif });
  }

  joindreJustificatifDepense(id: number, fichier: File): Observable<DepenseAgence> {
    const form = new FormData();
    form.append('fichier', fichier);
    return this.http.post<DepenseAgence>(`${this.base}/depenses/${id}/justificatif`, form,
      { context: new HttpContext().set(SANS_SUIVI, true) });
  }

  justificatifDepense(id: number): Observable<Blob> {
    return this.http.get(`${this.base}/depenses/${id}/justificatif`, { responseType: 'blob' });
  }

  chargesRecurrentes(agenceId: number, mois?: string): Observable<ChargeRecurrente[]> {
    return this.http.get<ChargeRecurrente[]>(`${this.base}/depenses/recurrentes`, { params: parametres({ agenceId, mois }) });
  }

  enregistrerChargeRecurrente(id: number | null, r: { agenceId: number; categorieId: number; libelle: string; montant: number;
                                                        jourEcheance: number; actif?: boolean }): Observable<ChargeRecurrente> {
    return id == null ? this.http.post<ChargeRecurrente>(`${this.base}/depenses/recurrentes`, r)
      : this.http.put<ChargeRecurrente>(`${this.base}/depenses/recurrentes/${id}`, r);
  }

  genererCharges(agenceId: number, mois: string, compteId: number | null):
    Observable<{ mois: string; creees: DepenseAgence[]; dejaReglees: string[] }> {
    return this.http.post<{ mois: string; creees: DepenseAgence[]; dejaReglees: string[] }>(`${this.base}/depenses/recurrentes/generation`,
      { agenceId, mois, compteId });
  }
}
