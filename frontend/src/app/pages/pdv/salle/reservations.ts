import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PlanSalles, Reservation, StatutReservation } from '../../../core/models/restauration';
import { RestaurationService } from '../../../core/services/restauration.service';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';

const LIBELLES: Record<StatutReservation, string> = {
  PREVUE: 'Attendue', ARRIVEE: 'Arrivee', ABSENTE: 'Pas venue', ANNULEE: 'Annulee'
};

/** Date locale au format des champs « date » (aaaa-mm-jj). */
function jourLocal(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** Reservations d'un jour : en prendre, les modifier, noter une arrivee ou une absence. */
@Component({
  selector: 'app-reservations-pdv',
  imports: [DatePipe, FormsModule, Modale, SaisieNombre],
  template: `
    <app-modale titre="Reservations" sousTitre="La table s'affiche reservee sur le plan deux heures avant" largeur="680px"
                [erreur]="erreur()" (ferme)="ferme.emit()">
      @if (edition()) {
        <form (ngSubmit)="enregistrer()">
          <div class="grille-formulaire">
            <div class="champ">
              <label for="r-nom">Nom du client *</label>
              <input id="r-nom" name="nom" required maxlength="80" [(ngModel)]="f.nom" />
            </div>
            <div class="champ">
              <label for="r-telephone">Telephone</label>
              <input id="r-telephone" name="telephone" type="tel" maxlength="30" [(ngModel)]="f.telephone" />
            </div>
            <div class="champ">
              <label for="r-date">Date *</label>
              <input id="r-date" name="date" type="date" required [min]="aujourdhui" [(ngModel)]="f.date" />
            </div>
            <div class="champ">
              <label for="r-heure">Heure *</label>
              <input id="r-heure" name="heure" type="time" required [(ngModel)]="f.heure" />
            </div>
            <div class="champ">
              <label for="r-couverts">Nombre de personnes *</label>
              <input id="r-couverts" name="couverts" type="number" min="1" max="200" required [(ngModel)]="f.couverts" />
            </div>
            <div class="champ">
              <label for="r-table">Table *</label>
              <select id="r-table" name="table" required [(ngModel)]="f.tableId">
                @for (t of tables(); track t.id) {
                  <option [ngValue]="t.id">{{ t.nom }} · {{ t.places }} places · {{ t.salle }}</option>
                }
              </select>
              @if (placesManquantes(); as m) { <small>Il manque {{ m }} place(s) : une table voisine se reunit a l'arrivee.</small> }
            </div>
          </div>
          <div class="champ">
            <label for="r-note">Note</label>
            <input id="r-note" name="note" maxlength="255" [(ngModel)]="f.note" placeholder="Ex. anniversaire, chaise bebe" />
          </div>
          <div class="actions-formulaire">
            <button class="bouton secondaire annuler" type="button" (click)="edition.set(null)">Annuler</button>
            <button class="bouton" type="submit" [disabled]="occupe() || !complet()">Enregistrer</button>
          </div>
        </form>
      } @else {
        <div class="barre">
          <div class="champ">
            <label for="r-jour">Jour</label>
            <input id="r-jour" type="date" [ngModel]="jour()" (ngModelChange)="choisirJour($event)" />
          </div>
          <button class="bouton" type="button" (click)="ouvrir()">+ Reserver une table</button>
        </div>
        <ul>
          @for (r of liste(); track r.id) {
            <li [class.close]="r.statut !== 'PREVUE'">
              <strong class="heure">{{ r.dateHeure | date: 'HH:mm' }}</strong>
              <span class="infos">
                <strong>{{ r.nom }}</strong>
                <small>Table {{ r.tableNom }} · {{ r.couverts }} pers.
                  @if (r.telephone) { · <a [href]="'tel:' + r.telephone">{{ r.telephone }}</a> }</small>
                @if (r.note) { <small>{{ r.note }}</small> }
              </span>
              @if (r.statut === 'PREVUE') {
                <span class="gestes">
                  <button class="bouton petit" type="button" (click)="arrivee.emit(r)">Arrive</button>
                  <button class="bouton secondaire petit info" type="button" (click)="ouvrir(r)">Modifier</button>
                  <button class="bouton secondaire petit" type="button" [disabled]="occupe()" (click)="statuer(r, 'ABSENTE')">Pas venu</button>
                  <button class="bouton secondaire petit" type="button" [disabled]="occupe()" (click)="statuer(r, 'ANNULEE')">Annuler</button>
                </span>
              } @else {
                <span class="gestes">
                  {{ libelles[r.statut] }}
                  @if (r.statut !== 'ARRIVEE') {
                    <button class="bouton secondaire petit" type="button" [disabled]="occupe()" (click)="statuer(r, 'PREVUE')">Remettre</button>
                  }
                </span>
              }
            </li>
          } @empty {
            <li class="vide">{{ liste() ? 'Aucune reservation ce jour.' : 'Chargement...' }}</li>
          }
        </ul>
      }
    </app-modale>
  `,
  styles: `
    .barre { display: flex; flex-wrap: wrap; align-items: end; justify-content: space-between; gap: 0.75rem; }
    ul { margin: 1rem 0 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: 0.5rem 1rem; padding: 0.7rem 0; border-top: 1px solid var(--couleur-bordure); }
    .close .infos, .close .heure { opacity: 0.6; }
    .heure { font-size: 1.15rem; font-variant-numeric: tabular-nums; }
    .infos { display: flex; flex: 1 1 180px; flex-direction: column; min-width: 0; }
    .infos small { color: var(--couleur-texte-doux); }
    .gestes { display: flex; flex-wrap: wrap; align-items: center; gap: 0.4rem; }
  `
})
export class ReservationsPdv implements OnInit {
  private readonly service = inject(RestaurationService);

  readonly plan = input.required<PlanSalles>();
  readonly ferme = output<void>();
  readonly arrivee = output<Reservation>();
  /** Une reservation a bouge : le plan se relit. */
  readonly change = output<void>();

  readonly libelles = LIBELLES;
  readonly aujourdhui = jourLocal(new Date());
  readonly jour = signal(this.aujourdhui);
  readonly liste = signal<Reservation[] | null>(null);
  readonly edition = signal<Reservation | 'nouvelle' | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly occupe = signal(false);

  f = this.vierge();

  readonly tables = computed(() => this.plan().salles.flatMap((s) =>
    s.tables.map((t) => ({ id: t.table.id, nom: t.table.nom, places: t.table.places, salle: s.salle.nom }))));

  ngOnInit(): void {
    this.charger();
  }

  choisirJour(jour: string): void {
    if (jour) {
      this.jour.set(jour);
      this.charger();
    }
  }

  ouvrir(r?: Reservation): void {
    const date = r ? new Date(r.dateHeure) : null;
    this.f = r && date
      ? {
          nom: r.nom, telephone: r.telephone ?? '', date: jourLocal(date), heure: date.toTimeString().slice(0, 5),
          couverts: r.couverts, tableId: r.tableId, note: r.note ?? ''
        }
      : { ...this.vierge(), date: this.jour() < this.aujourdhui ? this.aujourdhui : this.jour() };
    this.erreur.set(null);
    this.edition.set(r ?? 'nouvelle');
  }

  complet(): boolean {
    return !!(this.f.nom.trim() && this.f.date && this.f.heure && this.f.couverts && this.f.tableId);
  }

  placesManquantes(): number {
    const table = this.tables().find((t) => t.id === this.f.tableId);
    return table ? Math.max(0, (this.f.couverts ?? 0) - table.places) : 0;
  }

  enregistrer(): void {
    const edition = this.edition();
    if (!edition || !this.complet() || this.occupe()) {
      return;
    }
    const requete = {
      tableId: this.f.tableId!, nom: this.f.nom.trim(), telephone: this.f.telephone.trim() || null, couverts: this.f.couverts!,
      dateHeure: new Date(`${this.f.date}T${this.f.heure}`).toISOString(), note: this.f.note.trim() || null
    };
    this.executer(this.service.reserver(requete, edition === 'nouvelle' ? undefined : edition.id), () => {
      this.jour.set(this.f.date);
      this.edition.set(null);
    });
  }

  statuer(r: Reservation, statut: StatutReservation): void {
    this.executer(this.service.statuerReservation(r.id, statut));
  }

  private executer(appel: ReturnType<RestaurationService['reserver']>, apres?: () => void): void {
    this.occupe.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: () => {
        this.occupe.set(false);
        apres?.();
        this.charger();
        this.change.emit();
      },
      error: (e) => {
        this.occupe.set(false);
        this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  private charger(): void {
    const debut = new Date(`${this.jour()}T00:00`);
    const fin = new Date(debut);
    fin.setDate(fin.getDate() + 1);
    this.service.reservations(debut.toISOString(), fin.toISOString()).subscribe({
      next: (liste) => this.liste.set(liste),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement des reservations impossible.')
    });
  }

  private vierge() {
    return {
      nom: '', telephone: '', date: this.aujourdhui, heure: '', couverts: null as number | null,
      tableId: null as number | null, note: ''
    };
  }
}
