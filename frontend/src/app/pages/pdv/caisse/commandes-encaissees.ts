import { Injectable, inject, signal } from '@angular/core';
import { catchError, forkJoin, of } from 'rxjs';
import { BonRetrait } from '../../../core/models/lieux';
import { BonLivraison } from '../../../core/models/materiaux';
import { Page } from '../../../core/models/models';
import { Ticket, VenteResume } from '../../../core/models/pdv';
import { LieuxService } from '../../../core/services/lieux.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { PdvService } from '../../../core/services/pdv.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { SuiteDePages, cumulerPage } from '../../../shared/suite-liste';
import { AvisCaisse } from './avis-caisse';
import { ReglagesCaisse } from './reglages-caisse';

/** Commandes encaissees sur la session de caisse en cours, retrouvees pour reimprimer leurs documents. */
@Injectable()
export class CommandesEncaissees {
  private readonly service = inject(PdvService);
  private readonly materiauxService = inject(MateriauxService);
  private readonly lieuxService = inject(LieuxService);
  private readonly session = inject(SessionTravailService).courante;
  private readonly reglages = inject(ReglagesCaisse);
  private readonly avis = inject(AvisCaisse);

  readonly fenetre = signal(false);
  readonly page = signal<Page<VenteResume> | null>(null);
  private readonly suite = new SuiteDePages();
  readonly ouverte = signal<number | null>(null);
  readonly detail = signal<{ ticket: Ticket; retraits: BonRetrait[]; livraisons: BonLivraison[] } | null>(null);
  readonly erreur = signal<string | null>(null);
  recherche = '';
  private minuterie?: ReturnType<typeof setTimeout>;

  /** Les plus recentes d'abord. */
  ouvrirFenetre(): void {
    this.fenetre.set(true);
    this.ouverte.set(null);
    this.detail.set(null);
    this.erreur.set(null);
    this.page.set(null);
    this.recherche = '';
    this.charger();
  }

  /** Recherche par numero de commande, nom ou telephone du client, relancee apres la frappe. */
  rechercher(): void {
    clearTimeout(this.minuterie);
    this.minuterie = setTimeout(() => {
      this.ouverte.set(null);
      this.charger();
    }, 250);
  }

  chargerSuite(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }

  private charger(): void {
    const session = this.session();
    if (!session) {
      return;
    }
    this.service.ventes({ sessionId: session.id, q: this.recherche, page: this.suite.numero() }).subscribe({
      next: (p) => this.page.set(cumulerPage(this.page(), p)),
      error: (e) => this.erreur.set(this.avis.message(e, 'Chargement des commandes impossible.'))
    });
  }

  /** Deplie une commande : son ticket et ses bons, prets a reimprimer. */
  deplier(v: VenteResume): void {
    if (this.ouverte() === v.id) {
      this.ouverte.set(null);
      return;
    }
    this.ouverte.set(v.id);
    this.detail.set(null);
    this.erreur.set(null);
    const sansBons = of([] as never[]);
    forkJoin({
      ticket: this.service.ticket(v.id),
      retraits: this.lieuxService.actif() ? this.lieuxService.retraitsDeLaVente(v.id).pipe(catchError(() => sansBons)) : sansBons,
      livraisons: this.reglages.materiaux ? this.materiauxService.bonsDeLaVente(v.id).pipe(catchError(() => sansBons)) : sansBons
    }).subscribe({
      next: (d) => {
        if (this.ouverte() === v.id) {
          this.detail.set(d);
        }
      },
      error: (e) => this.erreur.set(this.avis.message(e, 'Commande ' + v.numero + ' introuvable.'))
    });
  }
}
