import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { SANS_SUIVI } from '../operation/operation.interceptor';
import { Injectable, computed, inject, signal, Signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Billettage } from '../models/pdv';
import { Page } from '../models/models';
import {
  Associe,
  Benefices,
  Coffre,
  CompteEntreprise,
  Degagement,
  EnAttenteTresorerie,
  EtatRemiseSession,
  RecetteAVerser,
  ApportFonds,
  CompteAssocie,
  DemandeDepotAssocie,
  DepotAssocie,
  FondsAssocie,
  FondsReserve,
  SyntheseVersements,
  PartAssocie,
  ReglagesPdv,
  Remise
} from '../models/options-pdv';

const CLE_REMISE_MAX = 'pdv.remise-max-caissier';

/**
 * Options du point de vente (benefices des associes, circuit des especes) :
 * l'etat des reglages, garde en memoire pour le menu et les ecrans, et les
 * appels de chaque option.
 */
@Injectable({ providedIn: 'root' })
export class OptionsPdvService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/pdv`;

  /** Reglages lus au demarrage ; indefinis tant qu'ils ne sont pas arrives. */
  readonly reglages = signal<ReglagesPdv | undefined>(undefined);
  readonly associesActif = computed(() => !!this.reglages()?.associesActif);
  readonly circuitActif = computed(() => !!this.reglages()?.circuitCaisseActif);
  readonly validationDepensesActive = computed(() => !!this.reglages()?.validationDepensesCaisse);
  readonly fondsReserveActif = computed(() => !!this.reglages()?.fondsReserveActif);
  /** Versement des associes possible avant la fin du mois. */
  readonly versementAssociesAnticipe = computed(() => !!this.reglages()?.versementAssociesAnticipe);
  /** Ouverture et fermeture des caisses par billettage (par defaut), sinon par montant total ; vaut aussi pour les remises et les depots. */
  readonly comptageParBillettage = computed(() => this.reglages()?.comptageParBillettage !== false);
  /** Validations en attente, pour la pastille du menu. */
  readonly enAttente = signal<EnAttenteTresorerie>({ remises: 0, degagements: 0 });

  charger(): void {
    this.http.get<ReglagesPdv>(`${this.base}/reglages`).subscribe({
      next: (r) => {
        this.reglages.set(r);
        // La caisse ouverte sans connexion controle les remises avec le dernier plafond connu.
        localStorage.setItem(CLE_REMISE_MAX, String(r.remiseMaxCaissierPourcent ?? 10));
      },
      error: () => this.reglages.set({ associesActif: false, circuitCaisseActif: false, ecartTolere: 0, validationDepensesCaisse: false, minutesVerrouCaisse: 5, remiseMaxCaissierPourcent: Number(localStorage.getItem(CLE_REMISE_MAX) ?? 10), fondsReserveActif: false })
    });
  }

  /** Lecture fraiche des reglages (ecran des reglages), qui met aussi a jour l'etat garde en memoire. */
  lireReglages(): Observable<ReglagesPdv> {
    return this.http.get<ReglagesPdv>(`${this.base}/reglages`).pipe(tap((r) => this.reglages.set(r)));
  }

  /** Facon de compter les especes, relue a chaque fenetre de comptage : elle a pu changer depuis la connexion. */
  modeComptage(): Signal<boolean> {
    this.lireReglages().subscribe({ error: () => undefined });
    return this.comptageParBillettage;
  }

  modifierReglages(r: ReglagesPdv): Observable<ReglagesPdv> {
    return this.http.put<ReglagesPdv>(`${this.base}/reglages`, r).pipe(tap((nouveaux) => this.reglages.set(nouveaux)));
  }

  // --------------------------------------------------- fonds de reserve

  fondsReserve(): Observable<FondsReserve> {
    return this.http.get<FondsReserve>(`${this.base}/fonds-reserve`);
  }

  /** Apport direct de l'entreprise au fonds (administrateur), depuis le compte de l'entreprise. */
  apportDirectFonds(montant: number, note: string | null): Observable<ApportFonds> {
    return this.http.post<ApportFonds>(`${this.base}/fonds-reserve/apports`, { montant, note });
  }

  // ------------------------------------------------- sous-compte des associes

  /** Depots qui attendent la decision de l'associe connecte (pastille du menu). */
  readonly depotsAValider = signal(0);

  rafraichirDepotsAValider(): void {
    this.http.get<number>(`${this.base}/associes/compte/a-valider`).subscribe({
      next: (n) => this.depotsAValider.set(n),
      error: () => this.depotsAValider.set(0)
    });
  }

  monCompteAssocie(): Observable<CompteAssocie> {
    return this.http.get<CompteAssocie>(`${this.base}/associes/compte`)
      .pipe(tap((c) => this.depotsAValider.set(c.depotsAValider)));
  }

  fondsVuParAssocie(): Observable<FondsAssocie> {
    return this.http.get<FondsAssocie>(`${this.base}/associes/fonds`);
  }

  apporterAuFonds(montant: number, note: string | null): Observable<ApportFonds> {
    return this.http.post<ApportFonds>(`${this.base}/associes/compte/apports`, { montant, note });
  }

  validerDepotAssocie(id: number): Observable<DepotAssocie> {
    return this.http.post<DepotAssocie>(`${this.base}/associes/depots/${id}/validation`, {});
  }

  refuserDepotAssocie(id: number, motif: string): Observable<DepotAssocie> {
    return this.http.post<DepotAssocie>(`${this.base}/associes/depots/${id}/refus`, { motif });
  }

  pieceDepotAssocie(id: number): Observable<Blob> {
    return this.http.get(`${this.base}/associes/depots/${id}/piece`, { responseType: 'blob' });
  }

  versementsAssocies(): Observable<SyntheseVersements> {
    return this.http.get<SyntheseVersements>(`${this.base}/associes/versements`);
  }

  compteAssocie(id: number): Observable<CompteAssocie> {
    return this.http.get<CompteAssocie>(`${this.base}/associes/${id}/compte`);
  }

  creerDepotAssocie(demande: DemandeDepotAssocie): Observable<DepotAssocie> {
    return this.http.post<DepotAssocie>(`${this.base}/associes/depots`, demande);
  }

  corrigerDepotAssocie(id: number, demande: DemandeDepotAssocie): Observable<DepotAssocie> {
    return this.http.put<DepotAssocie>(`${this.base}/associes/depots/${id}`, demande);
  }

  annulerDepotAssocie(id: number): Observable<DepotAssocie> {
    return this.http.post<DepotAssocie>(`${this.base}/associes/depots/${id}/annulation`, {});
  }

  joindrePieceDepotAssocie(id: number, fichier: File): Observable<DepotAssocie> {
    const form = new FormData();
    form.append('fichier', fichier);
    return this.http.post<DepotAssocie>(`${this.base}/associes/depots/${id}/piece`, form);
  }

  // ----------------------------------------------------------- associes

  associes(): Observable<Associe[]> {
    return this.http.get<Associe[]>(`${this.base}/associes`);
  }

  remplacerParts(associeId: number, parts: PartAssocie[]): Observable<Associe> {
    return this.http.put<Associe>(`${this.base}/associes/${associeId}/parts`, {
      parts: parts.map((p) => ({ articleId: p.articleId ?? null, categorieId: p.categorieId ?? null, taux: p.taux }))
    });
  }

  benefices(debut: Date, fin: Date): Observable<Benefices> {
    const params = new HttpParams().set('debut', debut.toISOString()).set('fin', fin.toISOString());
    return this.http.get<Benefices>(`${this.base}/associes/benefices`, { params });
  }

  // ------------------------------------------------------------ tresorerie

  rafraichirEnAttente(): void {
    this.http.get<EnAttenteTresorerie>(`${this.base}/tresorerie/en-attente`).subscribe({
      next: (e) => this.enAttente.set(e),
      error: () => this.enAttente.set({ remises: 0, degagements: 0 })
    });
  }

  etatSession(sessionId: number): Observable<EtatRemiseSession> {
    return this.http.get<EtatRemiseSession>(`${this.base}/tresorerie/sessions/${sessionId}`);
  }

  envoyerRemise(sessionId: number, billettage: Billettage | null, justification?: string, montant: number | null = null): Observable<Remise> {
    return this.http.post<Remise>(`${this.base}/tresorerie/sessions/${sessionId}/remises`, { billettage, justification, montant });
  }

  remisesEnAttente(): Observable<Remise[]> {
    return this.http.get<Remise[]>(`${this.base}/tresorerie/remises/en-attente`);
  }

  recettesAVerser(): Observable<RecetteAVerser[]> {
    return this.http.get<RecetteAVerser[]>(`${this.base}/tresorerie/recettes`);
  }

  verserRecette(sessionId: number): Observable<Remise> {
    return this.http.post<Remise>(`${this.base}/tresorerie/recettes/${sessionId}/validation`, {});
  }

  ecarterRecette(sessionId: number): Observable<Remise> {
    return this.http.delete<Remise>(`${this.base}/tresorerie/recettes/${sessionId}`);
  }

  historiqueRemises(page = 0): Observable<Page<Remise>> {
    return this.http.get<Page<Remise>>(`${this.base}/tresorerie/remises`, { params: new HttpParams().set('page', page) });
  }

  validerRemise(id: number, billettage: Billettage | null, commentaire?: string, montant: number | null = null): Observable<Remise> {
    return this.http.post<Remise>(`${this.base}/tresorerie/remises/${id}/validation`, { billettage, commentaire, montant })
      .pipe(tap(() => this.rafraichirEnAttente()));
  }

  refuserRemise(id: number, motif: string): Observable<Remise> {
    return this.http.post<Remise>(`${this.base}/tresorerie/remises/${id}/refus`, { motif })
      .pipe(tap(() => this.rafraichirEnAttente()));
  }

  coffre(): Observable<Coffre> {
    return this.http.get<Coffre>(`${this.base}/tresorerie/coffre`);
  }

  envoyerDegagement(depot: { billettage: Billettage | null; montant?: number | null; justification?: string; banque?: string | null;
                      referenceDepot: string; dateDepot: string }): Observable<Degagement> {
    return this.http.post<Degagement>(`${this.base}/tresorerie/degagements`, depot);
  }

  /** Bordereau envoye juste apres le depot deja confirme : pas de seconde confirmation. */
  joindrePieceDegagement(id: number, fichier: File): Observable<Degagement> {
    const form = new FormData();
    form.append('fichier', fichier);
    return this.http.post<Degagement>(`${this.base}/tresorerie/degagements/${id}/piece`, form,
      { context: new HttpContext().set(SANS_SUIVI, true) });
  }

  pieceDegagement(id: number): Observable<Blob> {
    return this.http.get(`${this.base}/tresorerie/degagements/${id}/piece`, { responseType: 'blob' });
  }

  degagementsEnAttente(): Observable<Degagement[]> {
    return this.http.get<Degagement[]>(`${this.base}/tresorerie/degagements/en-attente`);
  }

  historiqueDegagements(page = 0): Observable<Page<Degagement>> {
    return this.http.get<Page<Degagement>>(`${this.base}/tresorerie/degagements`, { params: new HttpParams().set('page', page) });
  }

  validerDegagement(id: number, montantValide: number, commentaire?: string): Observable<Degagement> {
    return this.http.post<Degagement>(`${this.base}/tresorerie/degagements/${id}/validation`, { montantValide, commentaire })
      .pipe(tap(() => this.rafraichirEnAttente()));
  }

  refuserDegagement(id: number, motif: string): Observable<Degagement> {
    return this.http.post<Degagement>(`${this.base}/tresorerie/degagements/${id}/refus`, { motif })
      .pipe(tap(() => this.rafraichirEnAttente()));
  }

  compteEntreprise(): Observable<CompteEntreprise> {
    return this.http.get<CompteEntreprise>(`${this.base}/tresorerie/compte-entreprise`);
  }
}
