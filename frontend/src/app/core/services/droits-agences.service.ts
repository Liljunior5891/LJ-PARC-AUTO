import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AgencesHorsLigneService } from './agences-hors-ligne.service';
import { DroitsAgences, DroitsMoi } from '../models/agences';

/** Ce que l'utilisateur connecte peut faire dans les agences, et les droits de chaque profil. */
@Injectable({ providedIn: 'root' })
export class DroitsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;
  /** Copies locales des lectures utiles a la saisie hors ligne. */
  private readonly horsLigne = inject(AgencesHorsLigneService);

  /** Droits et agences visibles, lus une fois puis gardes pour le menu et les ecrans. */
  readonly moi = signal<DroitsMoi | null>(null);

  chargerMoi(): Observable<DroitsMoi> {
    return this.horsLigne.avecCopie('moi', this.http.get<DroitsMoi>(`${this.base}/moi`)).pipe(tap((m) => this.moi.set(m)));
  }

  peut(permission: string): boolean {
    return this.moi()?.permissions.includes(permission) ?? false;
  }

  droits(): Observable<DroitsAgences> {
    return this.http.get<DroitsAgences>(`${this.base}/droits`);
  }

  enregistrerDroits(profils: { role: string; permissions: string[] }[]): Observable<DroitsAgences> {
    return this.http.put<DroitsAgences>(`${this.base}/droits`, profils);
  }
}
