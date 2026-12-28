import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { CaissierAgence, EtatCaisses, SessionCaisseAgence } from '../../../core/models/agences';
import { Page } from '../../../core/models/models';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { CaissesAgencesService } from '../../../core/services/caisses-agences.service';
import { Modale } from '../../../shared/modale';
import { COUPURES_FCFA, SaisieBillettage, versBillettage } from '../../../shared/session-caisse';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';

/**
 * Caisses des caissiers d'une agence, comme au point de vente : le superviseur
 * ouvre la caisse en comptant le fond (pris sur la caisse generale) et la
 * ferme en comptant le tiroir, le montant attendu sous les yeux. Un ecart se
 * justifie ; l'argent compte revient a la caisse generale.
 */
@Component({
  selector: 'app-caisses-agences',
  imports: [...VALIDATION_FORMULAIRE, DatePipe, DecimalPipe, FormsModule, Modale, SaisieBillettage, SuiteListe],
  templateUrl: './caisses-agences.html',
  styleUrls: ['../../pdv/caisses/caisses.scss', './caisses-agences.scss']
})
export class CaissesAgences implements OnInit {
  private readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceCaisses = inject(CaissesAgencesService);

  readonly etat = signal<EtatCaisses | null>(null);
  readonly historique = signal<Page<SessionCaisseAgence> | null>(null);
  private readonly suite = new SuiteDePages();
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurModale = signal<string | null>(null);
  readonly agences = computed(() => (this.serviceDroits.moi()?.agences ?? []).filter((a) => a.actif));
  agenceId: number | null = null;

  readonly aOuvrir = signal<CaissierAgence | null>(null);
  readonly aFermer = signal<SessionCaisseAgence | null>(null);
  readonly detail = signal<SessionCaisseAgence | null>(null);
  readonly aRejeter = signal<SessionCaisseAgence | null>(null);
  motifRejet = '';
  readonly quantites = signal<Record<number, number | null>>({});
  /** Comptage par montant total (reglage de l'administrateur) : le montant saisi. */
  readonly montant = signal<number | null>(null);
  readonly parBillettage = computed(() => this.serviceDroits.moi()?.comptageParBillettage !== false);
  justification = '';

  readonly totalCompte = computed(() => !this.parBillettage() ? Math.max(0, this.montant() ?? 0) :
    COUPURES_FCFA.reduce((s, v) => s + v * Math.max(0, Math.floor(this.quantites()[v] ?? 0)), 0));
  readonly ecart = computed(() => this.totalCompte() - (this.aFermer()?.soldeCaisse ?? 0));

  ngOnInit(): void {
    this.serviceDroits.chargerMoi().subscribe({
      next: (m) => {
        const actives = m.agences.filter((a) => a.actif);
        this.agenceId = actives[0]?.id ?? null;
        this.charger();
      }
    });
  }

  charger(): void {
    if (!this.agenceId) {
      return;
    }
    this.serviceCaisses.etatCaisses(this.agenceId).subscribe({
      next: (e) => this.etat.set(e),
      error: (e) => this.erreur.set(this.message(e, 'Chargement des caisses impossible.'))
    });
    this.historique.set(null);
    this.chargerHistorique();
  }

  chargerHistorique(): void {
    this.serviceCaisses.sessionsCaisse(this.agenceId, this.suite.numero()).subscribe({
      next: (p) => this.historique.set(cumulerPage(this.historique(), p))
    });
  }

  suiteHistorique(): void {
    if (this.suite.demander(this.historique())) {
      this.chargerHistorique();
    }
  }

  changerAgence(): void {
    this.succes.set(null);
    this.charger();
  }

  demanderOuverture(c: CaissierAgence): void {
    this.quantites.set({});
    this.montant.set(null);
    this.erreurModale.set(null);
    this.succes.set(null);
    this.aOuvrir.set(c);
  }

  ouvrir(): void {
    const c = this.aOuvrir();
    if (!c || !this.agenceId) {
      return;
    }
    this.serviceCaisses.ouvrirCaisse(this.agenceId, c.id, this.parBillettage() ? versBillettage(this.quantites()) : null,
      this.parBillettage() ? null : this.montant() ?? 0).subscribe({
      next: (s) => {
        this.aOuvrir.set(null);
        this.succes.set(`Caisse de ${s.caissierNom} ouverte (${s.numero}) avec un fond de ${s.fondInitial.toLocaleString('fr-FR')} F.`);
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Ouverture impossible.'))
    });
  }

  demanderFermeture(s: SessionCaisseAgence): void {
    // Caisse soumise : le comptage du caissier est repris, le superviseur le corrige au besoin.
    const quantites: Record<number, number | null> = {};
    for (const l of s.statut === 'SOUMISE' ? s.billettageSoumis : []) {
      quantites[l.valeur] = l.quantite;
    }
    this.quantites.set(quantites);
    // Montant total : celui soumis par le caissier, que le superviseur corrige au besoin.
    this.montant.set(s.statut === 'SOUMISE' ? (s.montantSoumis ?? null) : null);
    this.justification = s.statut === 'SOUMISE' ? (s.justificationSoumise ?? '') : '';
    this.erreurModale.set(null);
    this.succes.set(null);
    this.aFermer.set(s);
  }

  fermer(): void {
    const s = this.aFermer();
    if (!s) {
      return;
    }
    this.serviceCaisses.fermerCaisse(s.id, this.parBillettage() ? versBillettage(this.quantites()) : null,
      this.justification.trim() || undefined, this.parBillettage() ? null : this.montant() ?? 0).subscribe({
      next: (r) => {
        this.aFermer.set(null);
        const ecart = r.ecart ?? 0;
        this.succes.set(`Caisse de ${r.caissierNom} ${s.statut === 'SOUMISE' ? 'validee' : 'fermee'} : ${(r.montantCompte ?? 0).toLocaleString('fr-FR')} F remis à la caisse générale`
          + (ecart ? `, écart de ${ecart > 0 ? '+' : ''}${ecart.toLocaleString('fr-FR')} F.` : ', sans écart.'));
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Fermeture impossible.'))
    });
  }

  demanderRejet(s: SessionCaisseAgence): void {
    this.motifRejet = '';
    this.erreurModale.set(null);
    this.succes.set(null);
    this.aRejeter.set(s);
  }

  rejeter(): void {
    const s = this.aRejeter();
    if (!s || !this.motifRejet.trim()) {
      return;
    }
    this.serviceCaisses.rejeterCaisse(s.id, this.motifRejet.trim()).subscribe({
      next: (r) => {
        this.aRejeter.set(null);
        this.succes.set(`Comptage de ${r.caissierNom} rejeté : sa caisse est rouverte pour qu'il recompte.`);
        this.charger();
      },
      error: (e) => this.erreurModale.set(this.message(e, 'Rejet impossible.'))
    });
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
