import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  Bulletin, LigneBulletin, MODES_SALAIRE, ModePaiementSalaire, MoisPaie, NatureLigne, STATUTS_BULLETIN, libelleMois
} from '../../../core/models/paie';
import { Societe } from '../../../core/models/parametrage';
import { PaieService } from '../../../core/services/paie.service';
import { SocieteService } from '../../../core/services/societe.service';
import { imprimerBulletins } from '../../../shared/bulletin-paie';
import { ChampMontant } from '../../../shared/champ-montant';
import { Modale } from '../../../shared/modale';

/** Lignes du mois qui se modifient a la main. */
const MODIFIABLES = ['SAISIE', 'PRESENCE', 'AVANCE'];

function moisCourant(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/**
 * Bulletins du mois : preparation depuis les fiches, primes et retenues du
 * mois, validation puis paiement ; impression d'un bulletin ou de tout le mois.
 */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-bulletins-paie',
  imports: [IconeTrait, FormsModule, DecimalPipe, DatePipe, RouterLink, Modale, ChampMontant],
  templateUrl: './bulletins-paie.html',
  styleUrl: './bulletins-paie.scss'
})
export class BulletinsPaie implements OnInit {
  private readonly service = inject(PaieService);
  private readonly societes = inject(SocieteService);

  readonly statuts = STATUTS_BULLETIN;
  readonly modes = MODES_SALAIRE;
  readonly libelleMois = libelleMois;
  readonly natures: { code: NatureLigne; libelle: string }[] = [
    { code: 'GAIN', libelle: 'Prime / gain' },
    { code: 'DEDUCTION', libelle: 'Retenue sur le brut' },
    { code: 'RETENUE', libelle: 'Retenue sur le net' }
  ];

  readonly mois = signal(moisCourant());
  readonly donnees = signal<MoisPaie | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  private societe: Societe | null = null;

  readonly ouvert = signal<Bulletin | null>(null);
  readonly erreurBulletin = signal<string | null>(null);
  /** Primes et retenues du mois du bulletin ouvert, modifiables tant qu'il est brouillon. */
  lignesMois: LigneBulletin[] = [];
  readonly modifie = signal(false);

  readonly paiement = signal(false);
  formPaiement = { date: new Date().toISOString().slice(0, 10), mode: null as ModePaiementSalaire | null, reference: '' };

  readonly bulletins = computed(() => this.donnees()?.bulletins ?? []);
  readonly brouillons = computed(() => this.bulletins().filter((b) => b.statut === 'BROUILLON'));
  readonly valides = computed(() => this.bulletins().filter((b) => b.statut === 'VALIDE'));
  readonly totaux = computed(() => this.bulletins().reduce((t, b) => ({
    brut: t.brut + b.brut, net: t.net + b.netAPayer, patronal: t.patronal + b.cotisationsPatronales,
    irpp: t.irpp + b.irpp, paye: t.paye + (b.statut === 'PAYE' ? b.netAPayer : 0)
  }), { brut: 0, net: 0, patronal: 0, irpp: 0, paye: 0 }));
  readonly moisAVenir = computed(() => this.mois() > moisCourant());

  ngOnInit(): void {
    this.charger();
    this.societes.lire().subscribe({ next: (s) => (this.societe = s), error: () => undefined });
  }

  changerMois(m: string): void {
    if (m) {
      this.mois.set(m);
      this.charger();
    }
  }

  charger(): void {
    this.erreur.set(null);
    this.service.mois(this.mois()).subscribe({
      next: (d) => this.donnees.set(d),
      error: () => this.erreur.set('Chargement des bulletins impossible.')
    });
  }

  preparer(): void {
    this.action(this.service.preparer(this.mois()), (r) => `${r.crees} bulletin(s) prepare(s).`);
  }

  validerTout(): void {
    this.action(this.service.valider(this.brouillons().map((b) => b.id)), (r) => `${r.nombre} bulletin(s) valide(s).`);
  }

  ouvrirPaiement(): void {
    this.formPaiement = { date: new Date().toISOString().slice(0, 10), mode: null, reference: '' };
    this.paiement.set(true);
  }

  payer(): void {
    this.action(this.service.payer({ ids: this.valides().map((b) => b.id), ...this.formPaiement }), (r) => {
      this.paiement.set(false);
      return `${r.nombre} salaire(s) marque(s) paye(s).`;
    });
  }

  libelleMode(code?: ModePaiementSalaire): string {
    return this.modes.find((m) => m.code === code)?.libelle ?? '';
  }

  imprimerTout(): void {
    imprimerBulletins(this.bulletins().filter((b) => b.statut !== 'BROUILLON'), this.societe);
  }

  // ------------------------------------------------------------- bulletin ouvert

  ouvrir(b: Bulletin): void {
    this.erreurBulletin.set(null);
    this.afficher(b);
  }

  private afficher(b: Bulletin): void {
    this.ouvert.set(b);
    this.lignesMois = b.lignes.filter((l) => MODIFIABLES.includes(l.origine)).map((l) => ({ ...l }));
    this.modifie.set(false);
  }

  /** Lignes fixes du bulletin : salaire, primes fixes, puis cotisations et impot. */
  fixes(b: Bulletin, calcul: boolean): LigneBulletin[] {
    return b.lignes.filter((l) => (l.origine === 'CALCUL') === calcul && !MODIFIABLES.includes(l.origine));
  }

  ajouterLigne(nature: NatureLigne): void {
    this.lignesMois = [...this.lignesMois, {
      nature, origine: 'SAISIE', libelle: '', montant: 0, imposable: true, cotisable: true
    }];
    this.modifie.set(true);
  }

  retirerLigne(l: LigneBulletin): void {
    this.lignesMois = this.lignesMois.filter((x) => x !== l);
    this.modifie.set(true);
  }

  enregistrerLignes(): void {
    const b = this.ouvert();
    if (!b) {
      return;
    }
    const lignes = this.lignesMois.filter((l) => l.libelle.trim() && l.montant > 0);
    this.surBulletin(this.service.modifierLignes(b.id, lignes));
  }

  recalculer(): void {
    const b = this.ouvert();
    if (b) {
      this.surBulletin(this.service.recalculer(b.id));
    }
  }

  rouvrir(): void {
    const b = this.ouvert();
    if (b) {
      this.surBulletin(this.service.rouvrir(b.id));
    }
  }

  validerUn(): void {
    const b = this.ouvert();
    if (!b) {
      return;
    }
    this.enCours.set(true);
    this.service.valider([b.id]).subscribe({
      next: () => {
        this.enCours.set(false);
        this.ouvert.set(null);
        this.charger();
      },
      error: (e) => this.echecBulletin(e)
    });
  }

  supprimer(): void {
    const b = this.ouvert();
    if (!b) {
      return;
    }
    this.enCours.set(true);
    this.service.supprimer(b.id).subscribe({
      next: () => {
        this.enCours.set(false);
        this.ouvert.set(null);
        this.charger();
      },
      error: (e) => this.echecBulletin(e)
    });
  }

  imprimer(b: Bulletin): void {
    imprimerBulletins([b], this.societe);
  }

  private surBulletin(appel: ReturnType<PaieService['recalculer']>): void {
    this.enCours.set(true);
    this.erreurBulletin.set(null);
    appel.subscribe({
      next: (b) => {
        this.enCours.set(false);
        this.afficher(b);
        this.charger();
      },
      error: (e) => this.echecBulletin(e)
    });
  }

  private echecBulletin(e: { error?: { message?: string } }): void {
    this.enCours.set(false);
    this.erreurBulletin.set(e?.error?.message ?? 'Operation impossible.');
  }

  private action<T>(appel: import('rxjs').Observable<T>, message: (r: T) => string): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    appel.subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.succes.set(message(r));
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Operation impossible.');
      }
    });
  }
}
