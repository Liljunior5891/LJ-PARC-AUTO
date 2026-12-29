import { HttpBackend, HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface DemandeReservation {
  typeId: number; arrivee: string; depart: string; adultes: number; enfants: number; clientNom: string; telephone: string; email: string | null;
  paiement: 'ARRIVEE' | 'MOBILE_MONEY'; reseau: string | null; telephonePaiement: string | null;
}
export interface Hotel {
  code: string; nom: string; adresse?: string; ville?: string; telephone?: string; description?: string; logo?: string;
  heureArrivee: string; heureDepart: string; taxeSejour: number; acomptePourcent: number; paiementArrivee: boolean; paiementEnLigne: boolean;
}

export interface Offre { typeId: number; nom: string; description?: string; capacite: number; nuits: number; total: number; taxe: number; restantes: number; }

export interface Suivi {
  jeton: string; numero: string; statut: string; typeNom: string; arrivee: string; depart: string; nuits: number; adultes: number;
  clientNom: string; total: number; acompte?: number; paye: number; reseau?: string; message: string;
}

/** Reservation en ligne d'un hotel, sans compte : les intercepteurs de session sont laisses de cote. */
@Injectable({ providedIn: 'root' })
export class HotelPublicService {
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = `${environment.apiUrl}/public/hotel`;

  hotel(code: string): Observable<Hotel> {
    return this.http.get<Hotel>(`${this.base}/${encodeURIComponent(code)}`);
  }

  disponibilites(code: string, arrivee: string, depart: string, personnes: number): Observable<Offre[]> {
    return this.http.get<Offre[]>(`${this.base}/${encodeURIComponent(code)}/disponibilites`, { params: { arrivee, depart, personnes } });
  }

  reserver(code: string, demande: DemandeReservation): Observable<Suivi> {
    return this.http.post<Suivi>(`${this.base}/${encodeURIComponent(code)}/reservations`, demande);
  }

  suivi(code: string, jeton: string): Observable<Suivi> {
    return this.http.get<Suivi>(`${this.base}/${encodeURIComponent(code)}/reservations/${encodeURIComponent(jeton)}`);
  }
}
