import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { RouterLink } from '@angular/router';
import { Agence, CompteAgence, EtatSoldes, FamilleCompte, LigneRegistre, RequeteCompte, SoldesAgence, TypeCompte, VerificationSolde, ServiceFinancier } from '../../../core/models/agences';
import { Page } from '../../../core/models/models';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { AgencesService } from '../../../core/services/agences.service';
import { CatalogueAgencesService } from '../../../core/services/catalogue-agences.service';
import { SoldesAgencesService } from '../../../core/services/soldes-agences.service';
import { LogoService } from '../../../shared/logo-service';
import { Modale } from '../../../shared/modale';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { datesDePeriode } from '../../../shared/periodes';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { ChampMontant } from '../../../shared/champ-montant';

/** Comptes sans solde d'ouverture : ils sont alimentes depuis la caisse generale. */
const SANS_OUVERTURE: TypeCompte[] = ['CAISSE_CAISSIER', 'PETITE_CAISSE'];

const GROUPES_OUVERTURE: { code: string; titre: string; aide: string; types: TypeCompte[] }[] = [
  { code: 'especes', titre: 'Espèces', aide: 'Billets et pièces comptes dans la caisse de l’agence', types: ['CAISSE_GENERALE'] },
  { code: 'floats', titre: 'Floats des services', aide: 'Solde relevé chez chaque opérateur (application, USSD ou relevé)', types: ['FLOAT'] },
  { code: 'recharges', titre: 'Comptes de recharge', aide: 'Solde disponible pour recharger les cartes', types: ['RECHARGE'] },
  { code: 'banque', titre: 'Banque', aide: 'Solde du relevé bancaire', types: ['BANQUE'] },
  { code: 'autres', titre: 'Autres comptes', aide: 'Commissions déjà acquises et fonds d’exploitation', types: ['COMMISSIONS', 'FONDS_EXPLOITATION'] }
];

const FAMILLES: Record<FamilleCompte, string> = {
  CASH: 'Cash',
  VIRTUEL: 'Virtuel',
  BANQUE: 'Banque',
  COMMISSIONS: 'Commissions',
  FONDS: 'Fonds d\'exploitation'
};

/**
 * Soldes et tresorerie : toutes les agences pour l'administrateur, puis le
 * detail des comptes d'une agence. Chaque solde vient du registre des
 * mouvements, consultable compte par compte ; les soldes d'ouverture se
 * saisissent ici une fois par compte.
 */
@Component({
  selector: 'app-soldes-agences',
  imports: [...VALIDATION_FORMULAIRE, ChampMontant, FiltrePeriode, DatePipe, DecimalPipe, FormsModule, RouterLink, LogoService, Modale, SuiteListe],
  templateUrl: './soldes.html',
  styleUrl: './soldes.scss'
})
export class SoldesAgences implements OnInit {

  /** Catalogue des services, pour afficher leurs logos. */
  readonly catalogueLogos = signal<ServiceFinancier[]>([]);

  logoService(id?: number | null): string | null | undefined {
    return this.catalogueLogos().find((s) => s.id === id)?.logo;
  }
  readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceAgences = inject(AgencesService);
  private readonly serviceCatalogue = inject(CatalogueAgencesService);
  private readonly serviceSoldes = inject(SoldesAgencesService);

  readonly etat = signal<EtatSoldes | null>(null);
  readonly chargement = signal(true);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly interdit = signal(false);
  readonly familles = FAMILLES;

  /** Agence affichee ; nulle : toutes les agences (vue centralisee). */
  agenceId: number | null = null;
  readonly agence = computed<SoldesAgence | null>(() => {
    const e = this.etat();
    return e && this.agenceChoisie() ? e.agences.find((a) => a.id === this.agenceChoisie()) ?? null : null;
  });
  private readonly agenceChoisie = signal<number | null>(null);
  readonly plusieurs = computed(() => (this.serviceDroits.moi()?.agences.length ?? 0) > 1);

  // Registre d'un compte
  readonly compteRegistre = signal<CompteAgence | null>(null);
  readonly lignes = signal<Page<LigneRegistre> | null>(null);
  private readonly suite = new SuiteDePages();
  filtreDu = datesDePeriode('CE_MOIS').du;
  filtreAu = datesDePeriode('CE_MOIS').au;
  jourReconstitue = '';
  readonly soldeReconstitue = signal<{ jour: string; solde: number } | null>(null);

  // Soldes d'ouverture
  readonly ouverture = signal(false);
  montantsOuverture: Record<number, number | null> = {};
  observationOuverture = '';
  readonly erreurModale = signal<string | null>(null);
  /**
   * Comptes qui peuvent encore recevoir leur solde d'ouverture : actifs et
   * jamais ouverts, meme s'ils ont deja servi (une vente encaissee avant la
   * saisie). Les caisses des caissiers et les petites caisses partent de zero :
   * elles sont alimentees depuis la caisse generale.
   */
  readonly comptesOuvrables = computed(() => (this.agence()?.comptes ?? []).filter((c) => this.ouvrable(c)));
  /** Aucun compte de l'agence n'a encore de solde d'ouverture. */
  readonly premiereOuverture = computed(() => {
    const comptes = (this.agence()?.comptes ?? []).filter((c) => !SANS_OUVERTURE.includes(c.type));
    return comptes.length > 0 && comptes.every((c) => c.ouverture === 0);
  });
  /** Groupes du formulaire d'ouverture, dans l'ordre ou l'on compte. */
  readonly groupesOuverture = computed(() => {
    const comptes = (this.agence()?.comptes ?? []).filter((c) => c.actif && !SANS_OUVERTURE.includes(c.type));
    return GROUPES_OUVERTURE
      .map((g) => ({ ...g, comptes: comptes.filter((c) => g.types.includes(c.type)) }))
      .filter((g) => g.comptes.length);
  });

  // Compte bancaire / reglage d'un compte
  readonly compteEdite = signal<CompteAgence | 'nouveau' | null>(null);
  formulaireCompte: RequeteCompte & { type: TypeCompte } = { type: 'BANQUE' };

  readonly verification = signal<VerificationSolde[] | null>(null);

  /** Agences avec leur personnel, pour affecter une petite caisse a un caissier. */
  private readonly agencesDetail = signal<Agence[]>([]);
  /** Agence du compte en cours de saisie : l'agence affichee, ou celle choisie dans le formulaire (vue de toutes les agences). */
  readonly agenceFormulaire = signal<number | null>(null);
  readonly caissiersAgence = computed(() => (this.agencesDetail().find((a) => a.id === this.agenceFormulaire())?.utilisateurs ?? [])
    .filter((m) => m.actif && m.codes.includes('CAISSIER_AGENCE')));

  ngOnInit(): void {
    this.serviceCatalogue.catalogue().subscribe({ next: (c) => this.catalogueLogos.set(c) });
    this.serviceDroits.chargerMoi().subscribe({
      next: (moi) => {
        if (!moi.permissions.includes('SOLDES_CONSULTER')) {
          this.interdit.set(true);
          this.chargement.set(false);
          return;
        }
        // Une seule agence visible : on l'ouvre directement.
        if (moi.agences.length === 1) {
          this.agenceId = moi.agences[0].id;
        }
        this.charger();
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(this.message(e, 'Lecture de vos droits impossible.'));
      }
    });
  }

  charger(): void {
    this.chargement.set(true);
    this.serviceSoldes.soldes(this.agenceId).subscribe({
      next: (e) => {
        this.etat.set(e);
        this.agenceChoisie.set(this.agenceId);
        this.chargement.set(false);
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(this.message(e, 'Chargement des soldes impossible.'));
      }
    });
  }

  choisirAgence(id: number | null): void {
    this.agenceId = id;
    this.succes.set(null);
    this.verification.set(null);
    this.charger();
  }

  /** Comptes d'une famille, pour regrouper le tableau. */
  comptesDe(famille: FamilleCompte): CompteAgence[] {
    return (this.agence()?.comptes ?? []).filter((c) => c.famille === famille);
  }

  famillesPresentes(): FamilleCompte[] {
    const presentes = new Set((this.agence()?.comptes ?? []).map((c) => c.famille));
    return (Object.keys(FAMILLES) as FamilleCompte[]).filter((f) => presentes.has(f));
  }

  totalFamille(famille: FamilleCompte): number {
    return this.comptesDe(famille).filter((c) => c.actif && !c.bloque).reduce((s, c) => s + c.solde, 0);
  }

  // ----------------------------------------------------------- registre
  ouvrirRegistre(compte: CompteAgence): void {
    this.compteRegistre.set(compte);
    this.lignes.set(null);
    ({ du: this.filtreDu, au: this.filtreAu } = datesDePeriode('CE_MOIS'));
    this.jourReconstitue = '';
    this.soldeReconstitue.set(null);
    this.chargerRegistre();
  }

  chargerRegistre(): void {
    const compte = this.compteRegistre();
    if (!compte) {
      return;
    }
    this.serviceSoldes.registre(compte.id, this.suite.numero(), this.filtreDu || undefined, this.filtreAu || undefined).subscribe({
      next: (p) => this.lignes.set(cumulerPage(this.lignes(), p)),
      error: (e) => this.erreurModale.set(this.message(e, 'Lecture du registre impossible.'))
    });
  }

  suiteRegistre(): void {
    if (this.suite.demander(this.lignes())) {
      this.chargerRegistre();
    }
  }

  filtrerRegistre(): void {
    this.lignes.set(null);
    this.chargerRegistre();
  }

  reconstituer(): void {
    const compte = this.compteRegistre();
    if (!compte || !this.jourReconstitue) {
      return;
    }
    this.serviceSoldes.soldeAu(compte.id, this.jourReconstitue).subscribe({
      next: (r) => this.soldeReconstitue.set({ jour: r.jour, solde: r.solde }),
      error: (e) => this.erreurModale.set(this.message(e, 'Calcul impossible.'))
    });
  }

  // --------------------------------------------------- soldes d'ouverture
  ouvrirSaisieOuverture(): void {
    this.montantsOuverture = {};
    this.observationOuverture = '';
    this.erreurModale.set(null);
    this.ouverture.set(true);
  }

  ouvrable(c: CompteAgence): boolean {
    return c.actif && c.ouverture === 0 && !SANS_OUVERTURE.includes(c.type);
  }

  totalGroupe(comptes: CompteAgence[]): number {
    return comptes.reduce((s, c) => s + (this.ouvrable(c) ? Math.max(0, this.montantsOuverture[c.id] ?? 0) : c.ouverture), 0);
  }

  nombreSaisis(): number {
    return Object.values(this.montantsOuverture).filter((m) => m != null && m > 0).length;
  }

  totalOuverture(): number {
    return Object.values(this.montantsOuverture).reduce<number>((s, m) => s + (m && m > 0 ? m : 0), 0);
  }

  enregistrerOuverture(): void {
    const agence = this.agence();
    if (!agence) {
      return;
    }
    const soldes = Object.entries(this.montantsOuverture)
      .filter(([, m]) => m != null && m > 0)
      .map(([id, m]) => ({ compteId: Number(id), montant: Math.round(m as number) }));
    if (!soldes.length) {
      this.erreurModale.set('Saisissez au moins un solde.');
      return;
    }
    this.serviceSoldes.ouvrir(agence.id, soldes, this.observationOuverture.trim() || undefined).subscribe({
      next: (e) => {
        this.etat.set(e);
        this.ouverture.set(false);
        this.succes.set(`Soldes d'ouverture enregistrés pour ${agence.nom} : ${this.totalOuvertureTexte(soldes)}.`);
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Enregistrement impossible.'))
    });
  }

  private totalOuvertureTexte(soldes: { montant: number }[]): string {
    return `${soldes.length} compte(s), ${soldes.reduce((s, x) => s + x.montant, 0).toLocaleString('fr-FR')} F`;
  }

  // -------------------------------------------------------------- comptes
  nouveauCompte(type: TypeCompte = 'BANQUE'): void {
    this.formulaireCompte = { type, libelle: '', banque: '', numeroCompte: '', decouvertAutorise: 0, bloque: false, utilisateurId: null };
    const agences = (this.serviceDroits.moi()?.agences ?? []).filter((a) => a.actif);
    this.agenceFormulaire.set(this.agence()?.id ?? (agences.length === 1 ? agences[0].id : null));
    this.chargerPersonnel();
    this.erreurModale.set(null);
    this.compteEdite.set('nouveau');
  }

  modifierCompte(c: CompteAgence): void {
    this.formulaireCompte = {
      type: c.type, libelle: c.libelle, banque: c.banque ?? '', numeroCompte: c.numeroCompte ?? '',
      decouvertAutorise: c.decouvertAutorise, bloque: c.bloque, actif: c.actif, seuilAlerte: c.seuilAlerte ?? null,
      utilisateurId: c.utilisateurId ?? null
    };
    this.agenceFormulaire.set(c.agenceId);
    if (c.type === 'PETITE_CAISSE') {
      this.chargerPersonnel();
    }
    this.erreurModale.set(null);
    this.compteEdite.set(c);
  }

  enregistrerCompte(): void {
    const edition = this.compteEdite();
    const agenceId = this.agenceFormulaire();
    if (!edition || !agenceId) {
      return;
    }
    const f = this.formulaireCompte;
    const requete: RequeteCompte = {
      type: f.type, libelle: f.libelle?.trim(), banque: f.banque?.trim() || undefined,
      numeroCompte: f.numeroCompte?.trim() || undefined, decouvertAutorise: Math.max(0, Math.round(f.decouvertAutorise ?? 0)),
      bloque: !!f.bloque, actif: edition === 'nouveau' ? true : f.actif,
      seuilAlerte: f.seuilAlerte == null || (f.seuilAlerte as unknown) === '' ? null : Math.max(0, Math.round(f.seuilAlerte)),
      utilisateurId: f.type === 'PETITE_CAISSE' ? f.utilisateurId : undefined
    };
    const appel = edition === 'nouveau' ? this.serviceSoldes.creerCompte(agenceId, requete) : this.serviceSoldes.modifierCompte(edition.id, requete);
    appel.subscribe({
      next: (c) => {
        this.compteEdite.set(null);
        this.succes.set(`Compte ${c.libelle} enregistré.`);
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Enregistrement impossible.'))
    });
  }

  private chargerPersonnel(): void {
    if (!this.agencesDetail().length) {
      this.serviceAgences.agences().subscribe({ next: (l) => this.agencesDetail.set(l) });
    }
  }

  // --------------------------------------------------------- verification
  verifier(): void {
    const agence = this.agence();
    if (!agence) {
      return;
    }
    this.succes.set(null);
    this.serviceSoldes.verifier(agence.id).subscribe({
      next: (r) => {
        const ecarts = r.filter((v) => v.ecart !== 0);
        this.verification.set(ecarts);
        if (!ecarts.length) {
          this.succes.set(`Les ${r.length} soldes de ${agence.nom} correspondent exactement au registre.`);
        }
        this.charger();
      },
      error: (e) => this.erreur.set(this.message(e, 'Vérification impossible.'))
    });
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
