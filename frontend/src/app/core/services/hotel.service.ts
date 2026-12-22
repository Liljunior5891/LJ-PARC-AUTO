import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  Chambre, Encaissement, EtatChambreMenage, FicheReservation, LocationFlotte, PaiementHotel, Prestation, ReglagesHotel, Reservation,
  Saison, SejourOuvert, TableauBordHotel, TacheHotel, TypeChambre, TypeDisponible
} from '../models/hotel';

/** Module Hotellerie, cote personnel. */
@Injectable({ providedIn: 'root' })
export class HotelService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/hotel`;

  reglages(): Observable<ReglagesHotel> {
    return this.http.get<ReglagesHotel>(`${this.base}/reglages`);
  }

  modifierReglages(r: ReglagesHotel): Observable<ReglagesHotel> {
    return this.http.put<ReglagesHotel>(`${this.base}/reglages`, r);
  }

  types(): Observable<TypeChambre[]> {
    return this.http.get<TypeChambre[]>(`${this.base}/types`);
  }

  enregistrerType(id: number | null, t: Partial<TypeChambre>): Observable<TypeChambre> {
    return id ? this.http.put<TypeChambre>(`${this.base}/types/${id}`, t) : this.http.post<TypeChambre>(`${this.base}/types`, t);
  }

  supprimerType(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/types/${id}`);
  }

  saisons(): Observable<Saison[]> {
    return this.http.get<Saison[]>(`${this.base}/saisons`);
  }

  enregistrerSaison(id: number | null, s: Partial<Saison>): Observable<void> {
    return id ? this.http.put<void>(`${this.base}/saisons/${id}`, s) : this.http.post<void>(`${this.base}/saisons`, s);
  }

  supprimerSaison(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/saisons/${id}`);
  }

  chambres(): Observable<Chambre[]> {
    return this.http.get<Chambre[]>(`${this.base}/chambres`);
  }

  enregistrerChambre(id: number | null, c: Partial<Chambre>): Observable<Chambre> {
    return id ? this.http.put<Chambre>(`${this.base}/chambres/${id}`, c) : this.http.post<Chambre>(`${this.base}/chambres`, c);
  }

  prestations(): Observable<Prestation[]> {
    return this.http.get<Prestation[]>(`${this.base}/prestations`);
  }

  enregistrerPrestation(id: number | null, p: Partial<Prestation>): Observable<Prestation> {
    return id ? this.http.put<Prestation>(`${this.base}/prestations/${id}`, p) : this.http.post<Prestation>(`${this.base}/prestations`, p);
  }

  tableauBord(du: string, au: string): Observable<TableauBordHotel> {
    return this.http.get<TableauBordHotel>(`${this.base}/tableau-de-bord`, { params: { du, au } });
  }

  disponibilites(arrivee: string, depart: string, personnes: number): Observable<TypeDisponible[]> {
    return this.http.get<TypeDisponible[]>(`${this.base}/disponibilites`, { params: { arrivee, depart, personnes } });
  }

  planning(du: string, au: string): Observable<{ chambres: Chambre[]; reservations: Reservation[] }> {
    return this.http.get<{ chambres: Chambre[]; reservations: Reservation[] }>(`${this.base}/planning`, { params: { du, au } });
  }

  reservations(f: { du?: string; au?: string; actives?: boolean }): Observable<Reservation[]> {
    let p = new HttpParams();
    for (const [k, v] of Object.entries(f)) {
      if (v !== undefined && v !== null && v !== '') {
        p = p.set(k, String(v));
      }
    }
    return this.http.get<Reservation[]>(`${this.base}/reservations`, { params: p });
  }

  fiche(id: number): Observable<FicheReservation> {
    return this.http.get<FicheReservation>(`${this.base}/reservations/${id}`);
  }

  reserver(r: object): Observable<Reservation> {
    return this.http.post<Reservation>(`${this.base}/reservations`, r);
  }

  /** Client sans reservation : chambre, arrivee et paiement d'un seul geste. */
  installer(c: { reservation: object; arrivee: object; paiement: object | null }): Observable<FicheReservation> {
    return this.http.post<FicheReservation>(`${this.base}/client-present`, c);
  }

  modifier(id: number, r: object): Observable<Reservation> {
    return this.http.put<Reservation>(`${this.base}/reservations/${id}`, r);
  }

  annuler(id: number, motif: string): Observable<Reservation> {
    return this.http.post<Reservation>(`${this.base}/reservations/${id}/annuler`, { motif });
  }

  noShow(id: number): Observable<Reservation> {
    return this.http.post<Reservation>(`${this.base}/reservations/${id}/no-show`, {});
  }

  arriver(id: number, a: { pieceType: string; pieceNumero: string; nationalite?: string | null; forcer: boolean }): Observable<Reservation> {
    return this.http.post<Reservation>(`${this.base}/reservations/${id}/arrivee`, a);
  }

  ajusterDepart(id: number): Observable<Reservation> {
    return this.http.post<Reservation>(`${this.base}/reservations/${id}/ajuster-depart`, {});
  }

  partir(id: number): Observable<Reservation> {
    return this.http.post<Reservation>(`${this.base}/reservations/${id}/depart`, {});
  }

  ajouterExtra(id: number, e: object): Observable<unknown> {
    return this.http.post(`${this.base}/reservations/${id}/extras`, e);
  }

  annulerExtra(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/extras/${id}`);
  }

  locationsFlotte(): Observable<LocationFlotte[]> {
    return this.http.get<LocationFlotte[]>(`${this.base}/locations-flotte`);
  }

  encaisser(id: number, p: object): Observable<PaiementHotel> {
    return this.http.post<PaiementHotel>(`${this.base}/reservations/${id}/paiements`, p);
  }

  annulerPaiement(id: number, motif: string): Observable<PaiementHotel> {
    return this.http.post<PaiementHotel>(`${this.base}/paiements/${id}/annuler`, { motif });
  }

  encaissements(du: string, au: string): Observable<Encaissement[]> {
    return this.http.get<Encaissement[]>(`${this.base}/encaissements`, { params: { du, au } });
  }

  menage(): Observable<EtatChambreMenage[]> {
    return this.http.get<EtatChambreMenage[]>(`${this.base}/menage`);
  }

  changerEtat(chambreId: number, etat: string): Observable<void> {
    return this.http.put<void>(`${this.base}/chambres/${chambreId}/etat`, { etat });
  }

  taches(faites = false): Observable<TacheHotel[]> {
    return this.http.get<TacheHotel[]>(`${this.base}/taches`, { params: { faites } });
  }

  creerTache(t: object): Observable<void> {
    return this.http.post<void>(`${this.base}/taches`, t);
  }

  avancerTache(id: number, statut: string, assignee?: string | null): Observable<void> {
    return this.http.put<void>(`${this.base}/taches/${id}`, { statut, assignee });
  }

  /** Pour la caisse du point de vente. */
  noteDeChambre(): Observable<{ actif: boolean; sejours: SejourOuvert[] }> {
    return this.http.get<{ actif: boolean; sejours: SejourOuvert[] }>(`${environment.apiUrl}/pdv/note-de-chambre`);
  }
}
