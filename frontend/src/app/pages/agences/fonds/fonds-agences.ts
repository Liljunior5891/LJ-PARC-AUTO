import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { ApportAgence, Apporteur, CompteAgence, LigneFonds, SourceApport, SyntheseFonds } from '../../../core/models/agences';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { SoldesAgencesService } from '../../../core/services/soldes-agences.service';
import { FondsAgencesService } from '../../../core/services/fonds-agences.service';
import { Modale } from '../../../shared/modale';
import { ChampMontant } from '../../../shared/champ-montant';

/**
 * Fonds de roulement et apports de capitaux des agences.
 *
 * Fonds : un montant alloue par produit (float de chaque service, especes,
 * banque) ; leur somme est le besoin en fonds de roulement, compare aux soldes
 * reels pour voir ce qu'il reste a injecter.
 *
 * Apports : l'administrateur enregistre ce que chaque apporteur verse a une
 * agence, ou un montant du benefice qu'il reinvestit ; la part de chacun se
 * calcule sur ce qui a ete reellement verse.
 */
@Component({
  selector: 'app-fonds-agences',
  imports: [...VALIDATION_FORMULAIRE, ChampMontant, DatePipe, DecimalPipe, FormsModule, Modale],
  templateUrl: './fonds-agences.html',
  styleUrl: './fonds-agences.scss'
})
export class FondsAgences implements OnInit {
  private readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceSoldes = inject(SoldesAgencesService);
  private readonly serviceFonds = inject(FondsAgencesService);

  readonly synthese = signal<SyntheseFonds | null>(null);
  readonly apports = signal<ApportAgence[]>([]);
  readonly apporteurs = signal<Apporteur[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurModale = signal<string | null>(null);
  readonly agences = computed(() => (this.serviceDroits.moi()?.agences ?? []).filter((a) => a.actif));
  readonly admin = computed(() => this.serviceDroits.moi()?.administrateur ?? false);
  readonly apporteursActifs = computed(() => this.apporteurs().filter((a) => a.actif));
  /** Vide : toutes les agences (seulement s'il y en a plusieurs). */
  agenceId: number | null = null;
  onglet: 'fonds' | 'apports' = 'fonds';

  /** Fonds alloues en cours de saisie, par compte. */
  saisieFonds: Record<number, number | null> = {};

  // Saisie d'un apport
  readonly saisie = signal(false);
  readonly comptes = signal<CompteAgence[]>([]);
  readonly reperesBenefice = signal<{ resultat: number; reinvesti: number } | null>(null);
  f = this.vide();

  // Apporteurs
  readonly gestionApporteurs = signal(false);
  fa = { id: null as number | null, nom: '', telephone: '' };

  // Annulation
  readonly aAnnuler = signal<ApportAgence | null>(null);
  motif = '';

  ngOnInit(): void {
    this.serviceDroits.chargerMoi().subscribe({
      next: (m) => {
        const actives = m.agences.filter((a) => a.actif);
        this.agenceId = actives.length === 1 ? actives[0].id : null;
        this.charger();
        this.chargerApporteurs();
      }
    });
  }

  charger(): void {
    this.serviceFonds.fonds(this.agenceId).subscribe({
      next: (s) => {
        this.synthese.set(s);
        this.saisieFonds = {};
        s.agences.forEach((a) => a.lignes.forEach((l) => (this.saisieFonds[l.compteId] = l.fondAlloue ?? null)));
      },
      error: (e) => this.erreur.set(this.message(e, 'Chargement des fonds impossible.'))
    });
    this.serviceFonds.apports(this.agenceId).subscribe({
      next: (a) => this.apports.set(a),
      error: (e) => this.erreur.set(this.message(e, 'Chargement des apports impossible.'))
    });
  }

  chargerApporteurs(): void {
    this.serviceFonds.apporteurs().subscribe({ next: (a) => this.apporteurs.set(a) });
  }

  // ------------------------------------------------------------ fonds alloues
  fondModifie(l: LigneFonds): boolean {
    const saisi = this.saisieFonds[l.compteId];
    return (saisi ?? null) !== (l.fondAlloue ?? null);
  }

  enregistrerFond(l: LigneFonds): void {
    if (!this.fondModifie(l)) {
      return;
    }
    const saisi = this.saisieFonds[l.compteId];
    const valeur = saisi === null || saisi === undefined || (saisi as unknown) === '' ? null : Math.max(0, Math.round(saisi));
    this.serviceFonds.fixerFond(l.compteId, valeur).subscribe({
      next: () => {
        this.succes.set(`Fond alloué de ${l.libelle} : ${valeur === null ? 'retire' : valeur.toLocaleString('fr-FR') + ' F'}.`);
        this.erreur.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(this.message(e, 'Enregistrement du fond alloué impossible.'))
    });
  }

  // ------------------------------------------------------------------ apports
  nouveau(agenceId?: number, compteId?: number, montant?: number): void {
    this.f = this.vide();
    this.f.agenceId = agenceId ?? this.agenceId ?? this.agences()[0]?.id ?? null;
    this.f.apporteurId = this.apporteursActifs()[0]?.id ?? null;
    this.f.montant = montant ?? null;
    this.erreurModale.set(null);
    this.chargerComptes(compteId);
    this.saisie.set(true);
  }

  /** Bouton « Injecter » d'un produit en manque : l'apport arrive sur ce compte, du montant manquant. */
  injecter(agenceId: number, l: LigneFonds): void {
    this.nouveau(agenceId, l.compteId, l.ecart != null && l.ecart < 0 ? -l.ecart : undefined);
  }

  chargerComptes(compteId?: number): void {
    const agenceId = this.f.agenceId;
    this.comptes.set([]);
    this.reperesBenefice.set(null);
    if (!agenceId) {
      return;
    }
    this.serviceSoldes.soldes(agenceId).subscribe({
      next: (e) => {
        const liste = (e.agences[0]?.comptes ?? []).filter((c) => c.actif && c.type !== 'CAISSE_CAISSIER' && c.type !== 'PETITE_CAISSE');
        this.comptes.set(liste);
        this.f.compteId = compteId ?? liste.find((c) => c.type === 'CAISSE_GENERALE')?.id ?? liste[0]?.id ?? null;
        this.f.compteSourceId = liste.find((c) => c.type === 'COMMISSIONS')?.id ?? null;
      }
    });
    this.serviceFonds.fonds(agenceId).subscribe({
      next: (s) => this.reperesBenefice.set({ resultat: s.resultatMois, reinvesti: s.reinvestiMois })
    });
  }

  enregistrer(): void {
    const f = this.f;
    if (!f.agenceId || !f.compteId || !f.montant || f.montant <= 0) {
      return;
    }
    if (f.source === 'APPORTEUR' && !f.apporteurId) {
      this.erreurModale.set('Choisissez l\'apporteur, ou ajoutez-le d\'abord.');
      return;
    }
    if (f.source === 'BENEFICE' && !f.compteSourceId) {
      this.erreurModale.set('Choisissez le compte d\'ou sort le bénéfice.');
      return;
    }
    this.serviceFonds.enregistrerApport({
      agenceId: f.agenceId, source: f.source, montant: Math.round(f.montant), dateApport: f.dateApport || undefined,
      compteId: f.compteId, observations: f.observations.trim() || undefined,
      apporteurId: f.source === 'APPORTEUR' ? f.apporteurId : null,
      compteSourceId: f.source === 'BENEFICE' ? f.compteSourceId : null
    }).subscribe({
      next: (a) => {
        this.saisie.set(false);
        this.succes.set(`${a.numero} enregistré : ${a.montant.toLocaleString('fr-FR')} F vers ${a.compteNom}`
          + (a.apporteurNom ? ` (${a.apporteurNom}).` : ' (bénéfice réinvesti).'));
        this.charger();
        this.chargerApporteurs();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Enregistrement impossible.'))
    });
  }

  demanderAnnulation(a: ApportAgence): void {
    this.motif = '';
    this.erreurModale.set(null);
    this.aAnnuler.set(a);
  }

  annuler(): void {
    const a = this.aAnnuler();
    if (!a || !this.motif.trim()) {
      return;
    }
    this.serviceFonds.annulerApport(a.id, this.motif.trim()).subscribe({
      next: (r) => {
        this.aAnnuler.set(null);
        this.succes.set(`${r.numero} annulé.`);
        this.charger();
        this.chargerApporteurs();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Annulation impossible.'))
    });
  }

  // --------------------------------------------------------------- apporteurs
  ouvrirApporteurs(): void {
    this.fa = { id: null, nom: '', telephone: '' };
    this.erreurModale.set(null);
    this.gestionApporteurs.set(true);
  }

  modifierApporteur(a: Apporteur): void {
    this.fa = { id: a.id, nom: a.nom, telephone: a.telephone ?? '' };
  }

  enregistrerApporteur(): void {
    if (!this.fa.nom.trim()) {
      return;
    }
    const existant = this.apporteurs().find((a) => a.id === this.fa.id);
    this.serviceFonds.enregistrerApporteur(this.fa.id, {
      nom: this.fa.nom.trim(), telephone: this.fa.telephone.trim() || undefined, observations: existant?.observations, actif: existant?.actif ?? true
    }).subscribe({
      next: (a) => {
        this.fa = { id: null, nom: '', telephone: '' };
        this.erreurModale.set(null);
        this.chargerApporteurs();
        if (this.saisie() && !this.f.apporteurId) {
          this.f.apporteurId = a.id;
        }
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Enregistrement de l\'apporteur impossible.'))
    });
  }

  basculerApporteur(a: Apporteur): void {
    this.serviceFonds.enregistrerApporteur(a.id, { nom: a.nom, telephone: a.telephone, observations: a.observations, actif: !a.actif }).subscribe({
      next: () => this.chargerApporteurs(),
      error: (e) => this.erreurModale.set(this.message(e, 'Modification impossible.'))
    });
  }

  supprimerApporteur(a: Apporteur): void {
    this.serviceFonds.supprimerApporteur(a.id).subscribe({
      next: () => this.chargerApporteurs(),
      error: (e) => this.erreurModale.set(this.message(e, 'Suppression impossible.'))
    });
  }

  // ------------------------------------------------------------------- outils
  compteChoisi(): CompteAgence | undefined {
    return this.comptes().find((c) => c.id === this.f.compteId);
  }

  private vide() {
    return {
      agenceId: null as number | null, source: 'APPORTEUR' as SourceApport, apporteurId: null as number | null,
      montant: null as number | null, dateApport: new Date().toISOString().slice(0, 10), compteId: null as number | null,
      compteSourceId: null as number | null, observations: ''
    };
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
