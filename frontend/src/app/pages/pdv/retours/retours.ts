import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { RetourClient, StatutRetour } from '../../../core/models/materiaux';
import { Page } from '../../../core/models/models';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { Modale } from '../../../shared/modale';
import { SaisieRetourPdv } from '../../../shared/saisie-retour-pdv';
import { Onglet, OngletsInclines } from '../../../shared/onglets-inclines';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';

const LIBELLES: Record<StatutRetour, string> = {
  EN_ATTENTE: 'Attend le gerant',
  VALIDE: 'Valide',
  REFUSE: 'Refuse',
  ANNULE: 'Retire'
};

/**
 * Retours et echanges (Commerce general) : le client rapporte une marchandise deja
 * livree pour l'echanger. Le caissier saisit le retour depuis la vente ; le gerant
 * ou l'administrateur le valide. La valeur diminue d'abord ce que le client doit
 * sur la vente, le reste devient un avoir sur son compte : l'echange s'encaisse
 * ensuite a la caisse avec le moyen « Compte client ».
 */
@Component({
  selector: 'app-retours-pdv',
  imports: [FormsModule, DecimalPipe, DatePipe, Modale, OngletsInclines, SuiteListe, RouterLink, SaisieRetourPdv],
  templateUrl: './retours.html',
  styleUrl: './retours.scss'
})
export class RetoursPdv implements OnInit {
  private readonly service = inject(MateriauxService);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);
  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');
  readonly libelles = LIBELLES;

  readonly onglets: Onglet[] = [
    { id: 'EN_ATTENTE', libelle: 'En attente', icone: '⏳' },
    { id: 'VALIDE', libelle: 'Valides', icone: '✅' },
    { id: 'REFUSE', libelle: 'Refuses', icone: '⛔' },
    { id: 'TOUS', libelle: 'Tous', icone: '📋' }
  ];
  readonly filtre = signal<string>('EN_ATTENTE');
  readonly page = signal<Page<RetourClient> | null>(null);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly dernier = signal<RetourClient | null>(null);
  private readonly suite = new SuiteDePages();

  // Saisie d'un retour (fenetre partagee avec la caisse)
  readonly saisie = signal(false);
  numeroInitial: string | null = null;

  // Refus
  readonly aRefuser = signal<RetourClient | null>(null);
  motifRefus = '';

  ngOnInit(): void {
    const numero = this.route.snapshot.queryParamMap.get('vente');
    this.charger();
    if (numero) {
      this.numeroInitial = numero;
      this.saisie.set(true);
    }
  }

  choisirFiltre(id: string): void {
    this.filtre.set(id);
    this.charger();
  }

  charger(): void {
    this.chargement.set(true);
    const statut = this.filtre() === 'TOUS' ? null : (this.filtre() as StatutRetour);
    this.service.retours({ statut, page: this.suite.numero() }).subscribe({
      next: (p) => {
        this.page.set(cumulerPage(this.page(), p));
        this.chargement.set(false);
        this.erreur.set(null);
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.message ?? 'Lecture des retours impossible.');
      }
    });
  }

  /** Bas de la liste atteint : la page suivante rejoint les lignes deja affichees. */
  suiteListe(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }

  // ---------------------------------------------------------------- saisie

  nouveau(): void {
    this.numeroInitial = null;
    this.saisie.set(true);
  }

  /** Retour enregistre dans la fenetre de saisie. */
  enregistre(r: RetourClient): void {
    this.saisie.set(false);
    this.annoncer(r);
    this.filtre.set(r.statut === 'VALIDE' ? 'VALIDE' : 'EN_ATTENTE');
    this.charger();
  }

  // ------------------------------------------------------------ decisions

  valider(r: RetourClient): void {
    this.service.validerRetour(r.id).subscribe({
      next: (maj) => {
        this.annoncer(maj);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Validation impossible.')
    });
  }

  refuser(): void {
    const r = this.aRefuser();
    if (!r || !this.motifRefus.trim()) {
      return;
    }
    this.service.refuserRetour(r.id, this.motifRefus.trim()).subscribe({
      next: (maj) => {
        this.aRefuser.set(null);
        this.motifRefus = '';
        this.succes.set(`Retour ${maj.numero} refuse : rien n'a bouge.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Refus impossible.')
    });
  }

  retirer(r: RetourClient): void {
    this.service.annulerRetour(r.id).subscribe({
      next: (maj) => {
        this.succes.set(`Retour ${maj.numero} retire.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Retrait impossible.')
    });
  }

  imprimer(r: RetourClient): void {
    this.service.retourPdf(r.id).subscribe({
      next: (pdf) => this.service.ouvrirPdf(pdf),
      error: () => this.erreur.set('Bon de retour indisponible.')
    });
  }

  peutRetirer(r: RetourClient): boolean {
    return r.statut === 'EN_ATTENTE' && (this.estGestionnaire || r.auteurNom === this.auth.utilisateur()?.nomComplet);
  }

  private annoncer(r: RetourClient): void {
    this.erreur.set(null);
    this.dernier.set(r);
    if (r.statut === 'VALIDE') {
      const parts = [`Retour ${r.numero} valide : la marchandise est reprise.`];
      if (r.montantDeduit > 0) {
        parts.push(`${Math.round(r.montantDeduit).toLocaleString('fr-FR')} F retires de ce que ${r.clientNom} doit.`);
      }
      if (r.montantAvoir > 0) {
        parts.push(`Avoir de ${Math.round(r.montantAvoir).toLocaleString('fr-FR')} F sur le compte de ${r.clientNom} :`
          + ' encaissez l\'echange a la caisse avec « Compte client ».');
      }
      this.succes.set(parts.join(' '));
    } else {
      this.succes.set(`Retour ${r.numero} enregistre : il attend la validation du gerant. Rien ne bouge avant.`);
    }
  }
}
