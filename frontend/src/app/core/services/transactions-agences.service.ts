import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { SANS_SUIVI } from '../operation/operation.interceptor';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import {
  ApercuTransaction,
  ClientAgence,
  FiltresTransactions,
  ResumeTransactions,
  SaisieTransaction,
  Transaction
} from '../models/agences';
import { parametres } from './parametres';
import { avecCleOperation } from './agences-hors-ligne.service';

/** Les transactions faites pour les clients. */
@Injectable({ providedIn: 'root' })
export class TransactionsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  /** Apercu sans enregistrement : pas de confirmation demandee. */
  apercuTransaction(s: SaisieTransaction): Observable<ApercuTransaction> {
    return this.http.post<ApercuTransaction>(`${this.base}/transactions/apercu`, s,
      { context: new HttpContext().set(SANS_SUIVI, true) });
  }

  enregistrerTransaction(s: SaisieTransaction, cle?: string): Observable<Transaction> {
    return this.http.post<Transaction>(`${this.base}/transactions`, s, avecCleOperation(cle));
  }

  annulerTransaction(id: number, motif: string): Observable<Transaction> {
    return this.http.post<Transaction>(`${this.base}/transactions/${id}/annulation`, { motif });
  }

  transactions(f: FiltresTransactions, page: number): Observable<Page<Transaction>> {
    return this.http.get<Page<Transaction>>(`${this.base}/transactions`, { params: parametres(f).set('page', page).set('size', 30) });
  }

  resumeTransactions(f: FiltresTransactions): Observable<ResumeTransactions> {
    return this.http.get<ResumeTransactions>(`${this.base}/transactions/resume`, { params: parametres(f) });
  }

  clientsAgence(q: string): Observable<ClientAgence[]> {
    return this.http.get<ClientAgence[]>(`${this.base}/transactions/clients`, { params: new HttpParams().set('q', q) });
  }
}
