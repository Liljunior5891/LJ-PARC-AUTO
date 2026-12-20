import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { CommandeResume, HAUTEUR_PLAN, LARGEUR_PLAN, PlanSalles, Reservation, TablePlan } from '../../../core/models/restauration';
import { RestaurationService } from '../../../core/services/restauration.service';
import { Modale } from '../../../shared/modale';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { BandeauSession } from '../../../shared/bandeau-session';

/** Etat d'une table sur le plan, du plus calme au plus urgent. */
export type EtatTable = 'libre' | 'reservee' | 'occupee' | 'a-envoyer' | 'prete' | 'addition' | 'demande';

/** Intervalle de rafraichissement du plan : la cuisine et les collegues le font bouger. */
const RAFRAICHISSEMENT_MS = 8000;

/**
 * Plan de service : les tables de chaque salle a leur place, colorees selon
 * leur etat. Toucher une table libre l'ouvre ; toucher une table occupee
 * ouvre sa commande. Les commandes au comptoir ou a emporter, sans table,
 * sont listees a cote.
 */
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { erreurReseau } from '../../../core/services/agences-hors-ligne.service';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { DessinTable } from './dessin-table';
import { ReservationsPdv } from './reservations';

@Component({
  selector: 'app-salle-pdv',
  imports: [DessinTable, ReservationsPdv, SaisieNombre, DatePipe, DecimalPipe, FormsModule, RouterLink, Modale, BandeauSession],
  templateUrl: './salle.html',
  styleUrl: './salle.scss'
})
export class SallePdv implements OnInit {
  private readonly service = inject(RestaurationService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly sessions = inject(SessionTravailService);
  /** Coupure du reseau : la salle propose d'encaisser au comptoir hors ligne. */
  readonly horsLigne = inject(PdvHorsLigneService);
  /** Aucune caisse ouverte pour l'utilisateur : aucune table ne s'ouvre (le serveur le refuse aussi). */
  readonly salleFermee = computed(() => this.sessions.ouvertes()?.length === 0);

  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');
  readonly largeurPlan = LARGEUR_PLAN;
  readonly hauteurPlan = HAUTEUR_PLAN;

  readonly plan = signal<PlanSalles | null>(null);
  readonly salleChoisie = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly maintenant = signal(Date.now());

  // Ouverture d'une table ou d'une commande au comptoir
  readonly ouverture = signal<{ table?: TablePlan; reservation?: Reservation | null } | null>(null);
  /** La personne qui s'installe est le client attendu. */
  clientAttendu = false;
  readonly reservationsOuvertes = signal(false);
  couverts: number | null = null;
  libelle = '';
  readonly enCours = signal(false);

  readonly salle = computed(() => {
    const plan = this.plan();
    if (!plan || plan.salles.length === 0) {
      return null;
    }
    return plan.salles.find((s) => s.salle.id === this.salleChoisie()) ?? plan.salles[0];
  });

  readonly compteurs = computed(() => {
    const tables = this.plan()?.salles.flatMap((s) => s.tables) ?? [];
    // Des tables reunies partagent une commande : elle ne compte qu'une fois.
    const servies = tables.filter((t) => t.commande?.tableId === t.table.id);
    const commandes = [...servies.map((t) => t.commande!), ...(this.plan()?.sansTable ?? [])];
    return {
      libres: tables.filter((t) => !t.commande).length,
      reservees: tables.filter((t) => !t.commande && t.reservation).length,
      occupees: tables.filter((t) => t.commande).length,
      pretes: commandes.filter((c) => c.pretes > 0).length,
      retards: commandes.filter((c) => this.enRetard(c)).length,
      demandes: servies.filter((t) => t.commande!.aValider > 0 || t.commande!.appel).length
    };
  });

  ngOnInit(): void {
    // Copies du catalogue et ecran de caisse gardes d'avance, pour encaisser pendant une coupure.
    this.horsLigne.preparer();
    this.charger();
    const minuterie = setInterval(() => {
      this.maintenant.set(Date.now());
      this.charger();
    }, RAFRAICHISSEMENT_MS);
    this.destroyRef.onDestroy(() => clearInterval(minuterie));
  }

  libres(tables: TablePlan[]): number {
    return tables.filter((t) => !t.commande).length;
  }

  etat(commande?: CommandeResume | null): EtatTable {
    if (!commande) {
      return 'libre';
    }
    // Le client attend une reponse depuis son telephone : c'est le plus urgent.
    if (commande.aValider > 0 || commande.appel) {
      return 'demande';
    }
    if (commande.pretes > 0) {
      return 'prete';
    }
    if (commande.additionLe) {
      return 'addition';
    }
    if (commande.aEnvoyer > 0) {
      return 'a-envoyer';
    }
    return 'occupee';
  }

  etatTable(t: TablePlan): EtatTable {
    return !t.commande && t.reservation ? 'reservee' : this.etat(t.commande);
  }

  /** Chaises prises : un groupe remplit sa table, puis celles qui lui sont reunies. */
  assis(t: TablePlan): number {
    const c = t.commande;
    if (!c) {
      return 0;
    }
    let reste = c.couverts || Infinity;
    const tables = this.plan()?.salles.flatMap((s) => s.tables) ?? [];
    for (const id of [c.tableId, ...(c.tablesReunies ?? []).map((r) => r.id)]) {
      const places = tables.find((x) => x.table.id === id)?.table.places ?? 0;
      if (id === t.table.id) {
        return Math.min(reste, t.table.places);
      }
      reste = Math.max(0, reste - places);
    }
    return 0;
  }

  /** Table jointe a une autre, qui porte la commande. */
  jointe(t: TablePlan): boolean {
    return !!t.commande && t.commande.tableId !== t.table.id;
  }

  /** Appel du client, ou articles (du serveur ou du code QR) en attente de la caisse. */
  demande(commande: CommandeResume): string {
    if (commande.appel === 'ADDITION') {
      return '🧾 Addition';
    }
    if (commande.appel === 'SERVEUR') {
      return '🙋 Appel';
    }
    return `⏳ ${commande.aValider} a valider`;
  }

  /** Temps passe a table, en minutes ou en heures. */
  duree(commande: CommandeResume): string {
    return this.enClair(this.minutesDepuis(commande.ouverteLe));
  }

  /** Temps passe a attendre d'etre servi. */
  attente(commande: CommandeResume): string {
    return this.enClair(this.minutesDepuis(commande.attendDepuis!));
  }

  /** Le client attend depuis plus longtemps que le delai regle par le gerant. */
  enRetard(commande: CommandeResume): boolean {
    const delai = this.plan()?.delaiAlerteMinutes;
    return !!delai && !!commande.attendDepuis && this.minutesDepuis(commande.attendDepuis) >= delai;
  }

  private minutesDepuis(date: string): number {
    return Math.max(0, Math.floor((this.maintenant() - new Date(date).getTime()) / 60000));
  }

  private enClair(minutes: number): string {
    return minutes < 60 ? `${minutes} min` : `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`;
  }

  toucher(t: TablePlan): void {
    if (t.commande && !t.commande.id) {
      this.erreur.set(`La table ${t.table.nom} est servie par ${t.commande.serveurNom}.`);
      return;
    }
    if (t.commande) {
      void this.router.navigate(['/pdv/commandes', t.commande.id]);
      return;
    }
    if (this.refuserSiFermee()) {
      return;
    }
    this.preparer(t, t.reservation);
  }

  private preparer(table: TablePlan, reservation?: Reservation | null): void {
    this.couverts = reservation?.couverts ?? null;
    this.clientAttendu = !!reservation;
    this.erreur.set(null);
    this.ouverture.set({ table, reservation });
  }

  /** « Arrive » dans la liste des reservations : sa table s'ouvre. */
  arrivee(r: Reservation): void {
    this.reservationsOuvertes.set(false);
    if (this.refuserSiFermee()) {
      return;
    }
    const table = this.plan()?.salles.flatMap((s) => s.tables).find((t) => t.table.id === r.tableId);
    if (!table || table.commande) {
      this.erreur.set(`La table ${r.tableNom} est occupee : changez la table de la reservation de ${r.nom}, puis touchez « Arrive ».`);
      return;
    }
    this.preparer(table, r);
  }

  ouvrirComptoir(): void {
    if (this.refuserSiFermee()) {
      return;
    }
    this.libelle = '';
    this.couverts = null;
    this.clientAttendu = false;
    this.erreur.set(null);
    this.ouverture.set({});
  }

  confirmerOuverture(): void {
    const ouverture = this.ouverture();
    if (!ouverture || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.service
      .ouvrir({
        tableId: ouverture.table?.table.id,
        libelle: ouverture.table ? undefined : this.libelle,
        couverts: this.couverts || null,
        reservationId: this.clientAttendu ? ouverture.reservation?.id : undefined
      })
      .subscribe({
        next: (commande) => {
          this.enCours.set(false);
          this.ouverture.set(null);
          void this.router.navigate(['/pdv/commandes', commande.resume.id]);
        },
        error: (e) => {
          this.enCours.set(false);
          this.erreur.set(this.message(e, 'Ouverture impossible.'));
          this.charger();
        }
      });
  }

  private refuserSiFermee(): boolean {
    if (this.salleFermee()) {
      this.erreur.set('Caisse fermee : un gerant doit ouvrir la session avant toute commande.');
      return true;
    }
    return false;
  }

  charger(): void {
    this.service.plan().subscribe({
      next: (plan) => {
        this.plan.set(plan);
        this.erreur.set(null);
      },
      error: (e) => {
        if (erreurReseau(e)) {
          this.horsLigne.signalerCoupure();
        }
        if (!this.plan()) {
          this.erreur.set(this.message(e, 'Chargement du plan impossible.'));
        }
      }
    });
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
