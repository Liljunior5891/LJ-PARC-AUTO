import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { AgencesHorsLigneService, avecCleOperation } from './agences-hors-ligne.service';
import { ProduitCarte, StockCarte, SuiviCartes, VenteCarte } from '../models/agences';
import { parametres } from './parametres';

/** Les cartes a vendre : produits, stock et ventes. */
@Injectable({ providedIn: 'root' })
export class CartesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;
  /** Copies locales des lectures utiles a la saisie hors ligne. */
  private readonly horsLigne = inject(AgencesHorsLigneService);

  produitsCartes(): Observable<ProduitCarte[]> {
    return this.horsLigne.avecCopie('produits-cartes', this.http.get<ProduitCarte[]>(`${this.base}/cartes/produits`));
  }

  enregistrerProduitCarte(id: number | null, r: { nom: string; prixVente: number; seuilAlerte: number; actif?: boolean }): Observable<ProduitCarte> {
    return id == null ? this.http.post<ProduitCarte>(`${this.base}/cartes/produits`, r)
      : this.http.put<ProduitCarte>(`${this.base}/cartes/produits/${id}`, r);
  }

  stockCartes(agenceId: number): Observable<StockCarte[]> {
    return this.horsLigne.avecCopie('stock-cartes.' + agenceId,
      this.http.get<StockCarte[]>(`${this.base}/cartes/stock`, { params: new HttpParams().set('agenceId', agenceId) }));
  }

  entrerLotCartes(r: { agenceId: number; produitId: number; quantite: number; coutUnitaire: number; compteId?: number | null;
                       fournisseur?: string; reference?: string }): Observable<StockCarte[]> {
    return this.http.post<StockCarte[]>(`${this.base}/cartes/lots`, r);
  }

  vendreCartes(r: { agenceId: number; produitId: number; numeros: string[]; clientNom?: string; clientPrenom?: string;
                    clientTelephone: string }, cle?: string): Observable<VenteCarte> {
    return this.http.post<VenteCarte>(`${this.base}/cartes/ventes`, r, avecCleOperation(cle));
  }

  annulerVenteCartes(id: number, motif: string): Observable<VenteCarte> {
    return this.http.post<VenteCarte>(`${this.base}/cartes/ventes/${id}/annulation`, { motif });
  }

  ventesCartes(agenceId: number | null, page: number): Observable<Page<VenteCarte>> {
    return this.http.get<Page<VenteCarte>>(`${this.base}/cartes/ventes`, { params: parametres({ agenceId }).set('page', page).set('size', 30) });
  }

  suiviCartes(agenceId: number | null, du?: string, au?: string): Observable<SuiviCartes> {
    return this.http.get<SuiviCartes>(`${this.base}/cartes/suivi`, { params: parametres({ agenceId, du, au }) });
  }
}
