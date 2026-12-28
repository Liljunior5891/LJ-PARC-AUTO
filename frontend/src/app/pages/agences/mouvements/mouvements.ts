import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { ActivatedRoute } from '@angular/router';
import { CompteAgence, MouvementAgence, StatutMouvement, TypeMouvement } from '../../../core/models/agences';
import { Page } from '../../../core/models/models';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { SoldesAgencesService } from '../../../core/services/soldes-agences.service';
import { MouvementsAgencesService } from '../../../core/services/mouvements-agences.service';
import { Modale } from '../../../shared/modale';
import { PieceJointe } from '../../../shared/piece-jointe';
import { OngletsInclines } from '../../../shared/onglets-inclines';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { ChampMontant } from '../../../shared/champ-montant';

const TYPES: { code: TypeMouvement; libelle: string; aide: string }[] = [
  { code: 'APPROVISIONNEMENT', libelle: 'Approvisionnement', aide: 'Alimenter un float, le compte de recharge ou une caisse' },
  { code: 'TRANSFERT_INTERNE', libelle: 'Transfert interne', aide: 'Déplacer de l\'argent entre deux comptes de l\'agence' },
  { code: 'VERSEMENT_BANCAIRE', libelle: 'Versement bancaire', aide: 'Déposer des espèces ou du virtuel à la banque' },
  { code: 'RETRAIT_BANCAIRE', libelle: 'Retrait bancaire', aide: 'Retirer de l\'argent de la banque' },
  { code: 'CREDIT_COMMISSION', libelle: 'Crédit de commission', aide: 'Sortir ou recevoir des commissions' },
  { code: 'REGULARISATION', libelle: 'Régularisation', aide: 'Corriger le solde d\'un seul compte (toujours validé par un tiers)' },
  { code: 'AUTRE', libelle: 'Autre mouvement', aide: 'Tout autre mouvement autorisé entre deux comptes' }
];

const STATUTS: Record<StatutMouvement, string> = {
  EN_ATTENTE: 'En attente',
  VALIDE: 'Validé',
  REJETE: 'Rejeté',
  ANNULE: 'Annulé'
};

/**
 * Mouvements entre comptes d'une agence : ils ne creent ni recette ni
 * depense. Au-dela du seuil regle, ou pour une regularisation, une autre
 * personne habilitee les valide avant qu'ils ne touchent les soldes.
 */
@Component({
  selector: 'app-mouvements-agences',
  imports: [...VALIDATION_FORMULAIRE, ChampMontant, DatePipe, DecimalPipe, FormsModule, Modale, PieceJointe, OngletsInclines, SuiteListe],
  templateUrl: './mouvements.html',
  styleUrl: './mouvements.scss'
})
export class MouvementsAgences implements OnInit {
  readonly ongletsStatut = [
    { id: 'TOUS', libelle: 'Tous', icone: '📋' },
    { id: 'EN_ATTENTE', libelle: 'En attente', icone: '⏳' },
    { id: 'VALIDE', libelle: 'Validés', icone: '✅' },
    { id: 'REJETE', libelle: 'Rejetés', icone: '⛔' },
    { id: 'ANNULE', libelle: 'Annulés', icone: '↩' }
  ];
  readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceSoldes = inject(SoldesAgencesService);
  private readonly serviceMouvements = inject(MouvementsAgencesService);
  private readonly route = inject(ActivatedRoute);
  readonly types = TYPES;
  readonly statuts = STATUTS;

  readonly page = signal<Page<MouvementAgence> | null>(null);
  private readonly suite = new SuiteDePages();
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurModale = signal<string | null>(null);
  readonly agences = computed(() => (this.serviceDroits.moi()?.agences ?? []).filter((a) => a.actif));
  readonly comptes = signal<CompteAgence[]>([]);
  readonly comptesActifs = computed(() => this.comptes().filter((c) => c.actif));

  filtreAgence: number | null = null;
  filtreStatut: StatutMouvement | '' = '';

  choisirStatut(id: string): void {
    this.filtreStatut = id === 'TOUS' ? '' : (id as StatutMouvement);
    this.filtrer();
  }

  // Formulaire
  readonly saisie = signal(false);
  f: { agenceId: number | null; type: TypeMouvement; source: number | null; destination: number | null; compte: number | null;
       sens: 'AUGMENTER' | 'DIMINUER'; montant: number | null; motif: string; justification: string } = this.vide();
  fichier: File | null = null;

  readonly detail = signal<MouvementAgence | null>(null);
  readonly decision = signal<{ m: MouvementAgence; action: 'rejet' | 'annulation' } | null>(null);
  motifDecision = '';

  ngOnInit(): void {
    this.serviceDroits.chargerMoi().subscribe({
      next: () => {
        this.charger();
        // Depuis les soldes (« Alimenter ») : approvisionnement d'une petite caisse, depuis la caisse generale.
        const parametres = this.route.snapshot.queryParamMap;
        const destination = Number(parametres.get('approvisionner'));
        const agence = Number(parametres.get('agence'));
        if (destination && agence && this.serviceDroits.peut('MOUVEMENT_SAISIR')) {
          this.f = this.vide();
          this.f.agenceId = agence;
          this.fichier = null;
          this.erreurModale.set(null);
          this.chargerComptes(destination);
          this.saisie.set(true);
        }
      }
    });
  }

  charger(): void {
    this.serviceMouvements.mouvements({ agenceId: this.filtreAgence, statut: this.filtreStatut }, this.suite.numero()).subscribe({
      next: (p) => this.page.set(cumulerPage(this.page(), p)),
      error: (e) => this.erreur.set(this.message(e, 'Chargement des mouvements impossible.'))
    });
  }

  filtrer(): void {
    this.page.set(null);
    this.charger();
  }

  suiteListe(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }

  aideType(): string {
    return TYPES.find((t) => t.code === this.f.type)?.aide ?? '';
  }

  // ------------------------------------------------------------ saisie
  nouveau(): void {
    this.f = this.vide();
    this.f.agenceId = this.filtreAgence ?? this.agences()[0]?.id ?? null;
    this.fichier = null;
    this.erreurModale.set(null);
    this.chargerComptes();
    this.saisie.set(true);
  }

  chargerComptes(destination?: number): void {
    this.comptes.set([]);
    if (!this.f.agenceId) {
      return;
    }
    this.serviceSoldes.soldes(this.f.agenceId).subscribe({
      next: (e) => {
        const comptes = e.agences[0]?.comptes ?? [];
        this.comptes.set(comptes);
        const cible = destination ? comptes.find((c) => c.id === destination) : undefined;
        if (cible) {
          this.f.type = 'APPROVISIONNEMENT';
          this.f.destination = cible.id;
          this.f.source = comptes.find((c) => c.type === 'CAISSE_GENERALE')?.id ?? null;
          this.f.motif = `Approvisionnement de ${cible.libelle}`;
        }
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Lecture des comptes impossible.'))
    });
  }


  enregistrer(): void {
    const f = this.f;
    if (!f.agenceId || !f.montant || !f.motif.trim()) {
      return;
    }
    const regularisation = f.type === 'REGULARISATION';
    this.serviceMouvements.creerMouvement({
      agenceId: f.agenceId, type: f.type, montant: Math.round(f.montant), motif: f.motif.trim(),
      justification: f.justification.trim() || undefined,
      compteSourceId: regularisation ? null : f.source, compteDestinationId: regularisation ? null : f.destination,
      compteId: regularisation ? f.compte : null, sens: regularisation ? f.sens : undefined
    }).subscribe({
      next: (m) => {
        const fin = () => {
          this.saisie.set(false);
          this.succes.set(m.statut === 'VALIDE'
            ? `${m.reference} enregistré : ${m.typeLibelle.toLowerCase()} de ${m.montant.toLocaleString('fr-FR')} F appliqué aux soldes.`
            : `${m.reference} en attente de validation par une autre personne habilitée : les soldes ne bougent pas encore.`);
          this.filtrer();
        };
        if (this.fichier) {
          this.serviceMouvements.joindrePieceMouvement(m.id, this.fichier).subscribe({ next: fin, error: fin });
        } else {
          fin();
        }
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Enregistrement impossible.'))
    });
  }

  // ---------------------------------------------------------- decisions
  valider(m: MouvementAgence): void {
    this.serviceMouvements.validerMouvement(m.id).subscribe({
      next: (r) => {
        this.detail.set(null);
        this.succes.set(`${r.reference} validé : les soldes sont mis à jour.`);
        this.filtrer();
      },
      error: (e) => this.erreur.set(this.message(e, 'Validation impossible.'))
    });
  }

  demander(m: MouvementAgence, action: 'rejet' | 'annulation'): void {
    this.motifDecision = '';
    this.erreurModale.set(null);
    this.decision.set({ m, action });
  }

  confirmerDecision(): void {
    const d = this.decision();
    if (!d || !this.motifDecision.trim()) {
      return;
    }
    const appel = d.action === 'rejet'
      ? this.serviceMouvements.rejeterMouvement(d.m.id, this.motifDecision.trim())
      : this.serviceMouvements.annulerMouvement(d.m.id, this.motifDecision.trim());
    appel.subscribe({
      next: (r) => {
        this.decision.set(null);
        this.detail.set(null);
        this.succes.set(d.action === 'rejet' ? `${r.reference} rejeté.` : `${r.reference} annulé : l'écriture inverse est passée.`);
        this.filtrer();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Action impossible.'))
    });
  }

  ouvrirPiece(m: MouvementAgence): void {
    this.serviceMouvements.pieceMouvement(m.id).subscribe({
      next: (b) => {
        const url = URL.createObjectURL(b);
        window.open(url, '_blank');
        setTimeout(() => URL.revokeObjectURL(url), 60000);
      },
      error: () => this.erreur.set('Lecture de la pièce impossible.')
    });
  }

  private vide() {
    return {
      agenceId: null as number | null, type: 'APPROVISIONNEMENT' as TypeMouvement, source: null as number | null,
      destination: null as number | null, compte: null as number | null, sens: 'AUGMENTER' as 'AUGMENTER' | 'DIMINUER',
      montant: null as number | null, motif: '', justification: ''
    };
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
