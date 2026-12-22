import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  Absence, AccesParent, CompteParent, CoursEdt, Evaluation, Frais, Inscription, LigneFeuille, PaiementScolarite, ReglagesEcole,
  SalleEcole, Saisie, Sanction, StatutAppel, SyntheseBulletins, Ue
} from '../models/ecole';
import { Eleve } from '../models/examen';

type Filtres = Record<string, string | number | boolean | null | undefined>;

/** Module Ecole, cote personnel. La structure (classes, matieres, eleves, profs) vient d'ExamenService. */
@Injectable({ providedIn: 'root' })
export class EcoleService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/ecole`;

  private params(f: Filtres): HttpParams {
    let p = new HttpParams();
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && v !== '') {
        p = p.set(k, String(v));
      }
    }
    return p;
  }

  reglages(): Observable<ReglagesEcole> {
    return this.http.get<ReglagesEcole>(`${this.base}/reglages`);
  }

  modifierReglages(r: ReglagesEcole): Observable<ReglagesEcole> {
    return this.http.put<ReglagesEcole>(`${this.base}/reglages`, r);
  }

  mesCours(): Observable<{ classeId: number; matiereId: number }[]> {
    return this.http.get<{ classeId: number; matiereId: number }[]>(`${this.base}/mes-cours`);
  }

  eleves(etablissementId: number, classeId?: number | null): Observable<Eleve[]> {
    return this.http.get<Eleve[]>(`${this.base}/eleves`, { params: this.params({ etablissementId, classeId }) });
  }

  // --- scolarite
  frais(anneeId: number): Observable<Frais[]> {
    return this.http.get<Frais[]>(`${this.base}/frais`, { params: this.params({ anneeId }) });
  }

  enregistrerFrais(id: number | null, r: Partial<Frais>): Observable<Frais> {
    return id ? this.http.put<Frais>(`${this.base}/frais/${id}`, r) : this.http.post<Frais>(`${this.base}/frais`, r);
  }

  inscriptions(f: Filtres): Observable<Inscription[]> {
    return this.http.get<Inscription[]>(`${this.base}/inscriptions`, { params: this.params(f) });
  }

  inscription(id: number): Observable<Inscription> {
    return this.http.get<Inscription>(`${this.base}/inscriptions/${id}`);
  }

  inscrire(r: unknown): Observable<Inscription> {
    return this.http.post<Inscription>(`${this.base}/inscriptions`, r);
  }

  modifierInscription(id: number, r: unknown): Observable<Inscription> {
    return this.http.put<Inscription>(`${this.base}/inscriptions/${id}`, r);
  }

  annulerInscription(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/inscriptions/${id}`);
  }

  paiementsDe(inscriptionId: number): Observable<PaiementScolarite[]> {
    return this.http.get<PaiementScolarite[]>(`${this.base}/inscriptions/${inscriptionId}/paiements`);
  }

  encaisser(r: unknown): Observable<PaiementScolarite> {
    return this.http.post<PaiementScolarite>(`${this.base}/paiements`, r);
  }

  annulerPaiement(id: number, motif: string): Observable<PaiementScolarite> {
    return this.http.post<PaiementScolarite>(`${this.base}/paiements/${id}/annuler`, { motif });
  }

  journal(du: string, au: string): Observable<PaiementScolarite[]> {
    return this.http.get<PaiementScolarite[]>(`${this.base}/paiements`, { params: this.params({ du, au }) });
  }

  relancer(anneeId: number, classeId: number | null): Observable<{ envoyes: number }> {
    return this.http.post<{ envoyes: number }>(`${this.base}/relances`, null, { params: this.params({ anneeId, classeId }) });
  }

  // --- notes
  evaluations(classeId: number, periodeId: number): Observable<Evaluation[]> {
    return this.http.get<Evaluation[]>(`${this.base}/evaluations`, { params: this.params({ classeId, periodeId }) });
  }

  enregistrerEvaluation(id: number | null, r: unknown): Observable<unknown> {
    return id ? this.http.put(`${this.base}/evaluations/${id}`, r) : this.http.post(`${this.base}/evaluations`, r);
  }

  supprimerEvaluation(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/evaluations/${id}`);
  }

  saisie(id: number): Observable<Saisie> {
    return this.http.get<Saisie>(`${this.base}/evaluations/${id}/notes`);
  }

  enregistrerNotes(id: number, lignes: { eleveId: number; note: number | null; absent: boolean }[]): Observable<Saisie> {
    return this.http.put<Saisie>(`${this.base}/evaluations/${id}/notes`, lignes);
  }

  apprecier(classeId: number, r: { eleveId: number; periodeId: number; matiereId: number | null; texte: string }): Observable<void> {
    return this.http.put<void>(`${this.base}/appreciations`, r, { params: this.params({ classeId }) });
  }

  bulletins(classeId: number, periodeId: number): Observable<SyntheseBulletins> {
    return this.http.get<SyntheseBulletins>(`${this.base}/bulletins`, { params: this.params({ classeId, periodeId }) });
  }

  publier(classeId: number, periodeId: number): Observable<{ prevenus: number }> {
    return this.http.post<{ prevenus: number }>(`${this.base}/bulletins/publier`, null, { params: this.params({ classeId, periodeId }) });
  }

  retirerPublication(classeId: number, periodeId: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/bulletins/publier`, { params: this.params({ classeId, periodeId }) });
  }

  decider(classeId: number, decisions: { eleveId: number; decision: string | null }[]): Observable<void> {
    return this.http.put<void>(`${this.base}/decisions`, decisions, { params: this.params({ classeId }) });
  }

  ues(classeId: number): Observable<Ue[]> {
    return this.http.get<Ue[]>(`${this.base}/ues`, { params: this.params({ classeId }) });
  }

  enregistrerUe(id: number | null, r: unknown): Observable<void> {
    return id ? this.http.put<void>(`${this.base}/ues/${id}`, r) : this.http.post<void>(`${this.base}/ues`, r);
  }

  supprimerUe(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/ues/${id}`);
  }

  // --- vie scolaire
  feuille(classeId: number, date: string, heureDebut: string | null): Observable<LigneFeuille[]> {
    return this.http.get<LigneFeuille[]>(`${this.base}/appel`, { params: this.params({ classeId, date, heureDebut }) });
  }

  faireAppel(r: { classeId: number; date: string; heureDebut: string | null; heureFin: string | null; matiereId: number | null;
                  lignes: { eleveId: number; statut: StatutAppel; minutesRetard: number | null }[] }): Observable<{ prevenus: number }> {
    return this.http.post<{ prevenus: number }>(`${this.base}/appel`, r);
  }

  absences(classeId: number, du: string, au: string): Observable<Absence[]> {
    return this.http.get<Absence[]>(`${this.base}/absences`, { params: this.params({ classeId, du, au }) });
  }

  justifier(id: number, justifiee: boolean, motif: string | null): Observable<Absence> {
    return this.http.put<Absence>(`${this.base}/absences/${id}`, { justifiee, motif });
  }

  sanctions(classeId: number): Observable<Sanction[]> {
    return this.http.get<Sanction[]>(`${this.base}/sanctions`, { params: this.params({ classeId }) });
  }

  sanctionner(r: unknown): Observable<void> {
    return this.http.post<void>(`${this.base}/sanctions`, r);
  }

  supprimerSanction(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/sanctions/${id}`);
  }

  // --- emploi du temps
  salles(etablissementId: number): Observable<SalleEcole[]> {
    return this.http.get<SalleEcole[]>(`${this.base}/salles`, { params: this.params({ etablissementId }) });
  }

  enregistrerSalle(id: number | null, r: unknown): Observable<void> {
    return id ? this.http.put<void>(`${this.base}/salles/${id}`, r) : this.http.post<void>(`${this.base}/salles`, r);
  }

  cours(f: { classeId?: number | null; profId?: number | null; salleId?: number | null }): Observable<CoursEdt[]> {
    return this.http.get<CoursEdt[]>(`${this.base}/cours`, { params: this.params(f) });
  }

  enregistrerCours(id: number | null, r: unknown): Observable<CoursEdt> {
    return id ? this.http.put<CoursEdt>(`${this.base}/cours/${id}`, r) : this.http.post<CoursEdt>(`${this.base}/cours`, r);
  }

  supprimerCours(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/cours/${id}`);
  }

  // --- parents
  comptesParents(): Observable<CompteParent[]> {
    return this.http.get<CompteParent[]>(`${this.base}/parents`);
  }

  ouvrirParent(telephone: string): Observable<AccesParent> {
    return this.http.post<AccesParent>(`${this.base}/parents/acces`, { telephone });
  }

  desactiverParent(telephone: string): Observable<void> {
    return this.http.post<void>(`${this.base}/parents/desactiver`, { telephone });
  }
}
