import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ActivatedRoute } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { Page } from '../../../core/models/models';
import { CoutsVente, MODE_CHAMBRE, MODES_PAIEMENT_PDV, ModePaiementPdv, SessionCaisse, Ticket, VenteResume } from '../../../core/models/pdv';
import { FiltreVentes, PdvService, TotauxVentes } from '../../../core/services/pdv.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { SocieteService } from '../../../core/services/societe.service';
import { Modale } from '../../../shared/modale';
import { imprimerTicket } from '../../../shared/ticket-pdv';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { datesDePeriode } from '../../../shared/periodes';
import { FiltrePeriode } from '../../../shared/filtre-periode';

/** Historique des ventes, par periode ou par session de caisse : consultation, reimpression et annulation. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-ventes-pdv',
  imports: [IconeTrait, FiltrePeriode, SuiteListe, FormsModule, DecimalPipe, DatePipe, Modale, RouterLink],
  templateUrl: './ventes.html',
  styleUrl: './ventes.scss'
})
export class VentesPdv implements OnInit {
  private readonly service = inject(PdvService);
  private readonly auth = inject(AuthService);
  private readonly societeService = inject(SocieteService);
  private readonly route = inject(ActivatedRoute);

  readonly peutAnnuler = this.auth.aRole('ADMIN', 'GERANT');
  /** Point de vente et Marketplace : les ventes en ligne et au comptoir se cotoient ici. */
  readonly avecEnLigne = this.auth.aModule('MARKETPLACE');
  /** Canal filtre : tous, en ligne ou comptoir. */
  canal: '' | 'en-ligne' | 'comptoir' = '';
  readonly page = signal<Page<VenteResume> | null>(null);
  /** Ventes validees de la liste filtree : nombre, total et reste du. */
  readonly totaux = signal<TotauxVentes | null>(null);
  readonly modes = [...MODES_PAIEMENT_PDV, MODE_CHAMBRE];
  /** Numero de commande, nom ou telephone du client. */
  recherche = '';
  mode: ModePaiementPdv | null = null;
  caissier: string | null = null;
  private minuteurRecherche?: ReturnType<typeof setTimeout>;
  /** Filtre en cours : une reponse d'un filtre precedent (frappe rapide) est ignoree. */
  private generation = 0;
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  debut = datesDePeriode('CE_MOIS').du;
  fin = datesDePeriode('CE_MOIS').au;
  /** Session de caisse filtree : choisie dans la liste, ou passee par l'adresse depuis l'historique d'une caisse. */
  sessionId: number | null = null;
  /** Sessions recentes de toutes les caisses, pour le filtre (gerant et administrateur). */
  readonly sessions = signal<SessionCaisse[]>([]);
  private readonly suite = new SuiteDePages();

  readonly detail = signal<Ticket | null>(null);
  /** Cout d'achat FIFO de la vente ouverte : administrateur et gerant seulement. */
  readonly couts = signal<CoutsVente | null>(null);
  /** Lignes dont les lots d'achat sont deplies. */
  readonly lotsOuverts = signal<number[]>([]);
  readonly annulation = signal(false);
  motif = '';

  /** Quincaillerie : facture A4 des ventes, si l'administrateur l'a activee. */
  private readonly materiauxService = inject(MateriauxService);
  readonly materiaux = this.auth.estMateriaux();
  readonly factureA4 = signal(false);

  facture(t: Ticket): void {
    this.materiauxService.facturePdf(t.id).subscribe({
      next: (pdf) => this.materiauxService.ouvrirPdf(pdf),
      error: () => this.erreur.set('Facture indisponible.')
    });
  }

  ngOnInit(): void {
    if (this.materiaux) {
      this.materiauxService.reglages().subscribe({ next: (r) => this.factureA4.set(r.factureA4) });
    }
    const session = this.route.snapshot.queryParamMap.get('session');
    this.sessionId = session ? Number(session) : null;
    if (this.peutAnnuler) {
      this.service.sessions(0, undefined, 100).subscribe({ next: (p) => this.sessions.set(p.content) });
    }
    this.charger();
  }

  choisirSession(id: number | null): void {
    this.sessionId = id;
    this.charger();
  }

  filtrer(): void {
    this.sessionId = null;
    this.charger();
  }

  choisirCanal(canal: '' | 'en-ligne' | 'comptoir'): void {
    this.canal = canal;
    this.charger();
  }

  /** La liste suit la frappe, sans bouton a cliquer. */
  rechercher(): void {
    clearTimeout(this.minuteurRecherche);
    this.minuteurRecherche = setTimeout(() => this.charger(), 300);
  }

  /** Remet la recherche et les filtres a zero (la periode reste). */
  effacerFiltres(): void {
    this.recherche = '';
    this.mode = null;
    this.caissier = null;
    this.charger();
  }

  filtresActifs(): boolean {
    return !!this.recherche.trim() || !!this.mode || !!this.caissier;
  }

  /** Bas de la liste atteint : la page suivante rejoint les lignes deja affichees. */
  changerPage(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }

  charger(): void {
    // Bornes en heure locale : « le 31 » commence a minuit au comptoir, pas a minuit UTC.
    const debut = new Date(`${this.debut}T00:00:00`);
    const fin = new Date(`${this.fin}T00:00:00`);
    fin.setDate(fin.getDate() + 1);
    const filtre: FiltreVentes = {
      debut: debut.toISOString(),
      fin: fin.toISOString(),
      sessionId: this.sessionId ?? undefined,
      enLigne: this.canal === '' ? undefined : this.canal === 'en-ligne',
      q: this.recherche,
      mode: this.mode,
      caissier: this.caissier
    };
    const numero = this.suite.numero();
    if (numero === 0) {
      this.generation++;
    }
    const generation = this.generation;
    const aJour = () => generation === this.generation;
    if (numero === 0) {
      this.service.totauxVentes(filtre).subscribe({
        next: (t) => aJour() && this.totaux.set(t),
        error: () => aJour() && this.totaux.set(null)
      });
    }
    this.service
      .ventes({ ...filtre, page: numero })
      .subscribe({
        next: (p) => aJour() && this.page.set(cumulerPage(this.page(), p)),
        error: () => this.erreur.set('Chargement des ventes impossible.')
      });
  }

  ouvrir(vente: VenteResume): void {
    this.couts.set(null);
    this.lotsOuverts.set([]);
    this.service.ticket(vente.id).subscribe({ next: (t) => this.detail.set(t) });
    if (this.peutAnnuler) {
      this.service.coutsVente(vente.id).subscribe({
        next: (c) => {
          this.couts.set(c);
          // Le prix d'achat a change entre les lots : le detail s'ouvre de lui-meme.
          this.lotsOuverts.set(c.lignes.map((l, i) => (l.plusieursCouts ? i : -1)).filter((i) => i >= 0));
        },
        error: () => this.couts.set(null)
      });
    }
  }

  basculerLots(index: number): void {
    const ouverts = this.lotsOuverts();
    this.lotsOuverts.set(ouverts.includes(index) ? ouverts.filter((i) => i !== index) : [...ouverts, index]);
  }

  imprimer(ticket: Ticket): void {
    // Commerce general : recu en plus gros caracteres, avec la mention de non-reprise des reglages.
    const imprimerAvec = (mention: string | null | undefined) => {
      const options = this.materiaux ? { grand: true, mentionNonRetour: mention } : {};
      this.societeService.lire().subscribe({
        next: (societe) => imprimerTicket(ticket, societe, options),
        error: () => imprimerTicket(ticket, null, options)
      });
    };
    if (!this.materiaux) {
      imprimerAvec(null);
      return;
    }
    this.materiauxService.reglages().subscribe({
      next: (r) => imprimerAvec(r.mentionNonRetour),
      error: () => imprimerAvec(null)
    });
  }

  annuler(ticket: Ticket): void {
    this.service.annuler(ticket.id, this.motif).subscribe({
      next: (t) => {
        this.detail.set(t);
        this.annulation.set(false);
        this.motif = '';
        this.succes.set(`Commande ${t.numero} annulee ; les articles sont revenus en stock.`);
        this.charger();
      },
      error: (e) => this.erreur.set((e as { error?: { message?: string } })?.error?.message ?? 'Annulation impossible.')
    });
  }
}
