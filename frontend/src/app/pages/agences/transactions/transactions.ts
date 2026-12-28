import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { FiltresTransactions, ResumeTransactions, ServiceFinancier, Transaction } from '../../../core/models/agences';
import { Page } from '../../../core/models/models';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { CatalogueAgencesService } from '../../../core/services/catalogue-agences.service';
import { TransactionsAgencesService } from '../../../core/services/transactions-agences.service';
import { ActivatedRoute, Router } from '@angular/router';
import { LogoService, attributsOption } from '../../../shared/logo-service';
import { MaCaisseAgence } from '../caisses/ma-caisse-agence';
import { Modale } from '../../../shared/modale';
import { FormulaireTransaction } from './formulaire-transaction';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { datesDePeriode } from '../../../shared/periodes';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { ChampMontant } from '../../../shared/champ-montant';

/**
 * Historique des transactions avec recherche et filtres (periode, service,
 * reseau, operation, statut, montant, reference). Un caissier ne voit que ses
 * operations ; l'annulation, motivee, passe par l'ecriture inverse.
 */
@Component({
  selector: 'app-transactions-agences',
  imports: [...VALIDATION_FORMULAIRE, ChampMontant, FiltrePeriode, DatePipe, DecimalPipe, FormsModule, FormulaireTransaction, LogoService, MaCaisseAgence, Modale, SuiteListe],
  templateUrl: './transactions.html',
  styleUrl: './transactions.scss'
})
export class TransactionsAgences implements OnInit {
  readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceCatalogue = inject(CatalogueAgencesService);
  private readonly serviceTransactions = inject(TransactionsAgencesService);

  readonly catalogue = signal<ServiceFinancier[]>([]);
  readonly opt = attributsOption;

  /** Logo du reseau de la transaction, sinon celui de son service. */
  logoDe(t: Transaction): string | null | undefined {
    const s = this.catalogue().find((x) => x.id === t.serviceId);
    return s?.reseaux.find((r) => r.id === t.reseauId)?.logo ?? s?.logo;
  }
  readonly page = signal<Page<Transaction> | null>(null);
  readonly resume = signal<ResumeTransactions | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurModale = signal<string | null>(null);
  private readonly suite = new SuiteDePages();

  f: FiltresTransactions = { ...datesDePeriode('CE_MOIS'), statut: '' };
  readonly serviceFiltre = computed(() => this.catalogue().find((s) => s.id === this.serviceFiltreId()));
  private readonly serviceFiltreId = signal<number | null>(null);

  readonly detail = signal<Transaction | null>(null);
  readonly aAnnuler = signal<Transaction | null>(null);
  motif = '';

  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  /** Fenetre de saisie d'une nouvelle transaction. */
  readonly saisieOuverte = signal(false);

  ngOnInit(): void {
    // « Nouvelle transaction » du menu arrive ici avec ?nouvelle=1 : la fenetre s'ouvre, le parametre s'efface.
    this.route.queryParamMap.subscribe((p) => {
      if (p.get('nouvelle')) {
        this.saisieOuverte.set(true);
        this.router.navigate([], { relativeTo: this.route, queryParams: {}, replaceUrl: true });
      }
    });
    this.serviceDroits.chargerMoi().subscribe();
    this.serviceCatalogue.catalogue().subscribe({ next: (c) => this.catalogue.set(c) });
    this.charger();
  }

  charger(): void {
    this.serviceTransactions.transactions(this.f, this.suite.numero()).subscribe({
      next: (p) => this.page.set(cumulerPage(this.page(), p)),
      error: (e) => this.erreur.set(this.message(e, 'Chargement de l\'historique impossible.'))
    });
    if (this.page() == null || this.page()!.number === 0) {
      this.serviceTransactions.resumeTransactions(this.f).subscribe({ next: (r) => this.resume.set(r) });
    }
  }

  filtrer(): void {
    this.page.set(null);
    this.serviceFiltreId.set(this.f.serviceId ?? null);
    this.charger();
  }

  changerService(): void {
    this.f.typeOperationId = null;
    this.f.reseauId = null;
    this.filtrer();
  }

  /** Transaction validee dans la fenetre : message et liste a jour. */
  transactionEnregistree(t: Transaction): void {
    this.succes.set(`${t.reference} validée : ${t.typeLibelle} ${t.reseauNom ?? t.serviceNom} de ${t.montant.toLocaleString('fr-FR')} F, `
      + `commission ${t.commission.toLocaleString('fr-FR')} F.`);
    this.filtrer();
  }

  suiteListe(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }

  demanderAnnulation(t: Transaction): void {
    this.motif = '';
    this.erreurModale.set(null);
    this.aAnnuler.set(t);
  }

  annuler(): void {
    const t = this.aAnnuler();
    if (!t || !this.motif.trim()) {
      return;
    }
    this.serviceTransactions.annulerTransaction(t.id, this.motif.trim()).subscribe({
      next: (r) => {
        this.aAnnuler.set(null);
        this.detail.set(null);
        this.succes.set(`${r.reference} annulée : l'écriture inverse a été passée au registre.`);
        this.filtrer();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Annulation impossible.'))
    });
  }


  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
