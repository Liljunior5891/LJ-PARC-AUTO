import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import {
  CONTRATS, ComptePaie, ElementFixe, EmployePaie, EmployePaieRequete, FichePresenceLibre, MODES_SALAIRE
} from '../../../core/models/paie';
import { PaieService } from '../../../core/services/paie.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { Modale } from '../../../shared/modale';

/** Personnel de la paie : fiche, contrat, salaire, primes fixes, paiement ; import depuis la Presence. */
@Component({
  selector: 'app-employes-paie',
  imports: [FormsModule, DecimalPipe, Modale, ChampMontant],
  templateUrl: './employes-paie.html',
  styleUrl: './employes-paie.scss'
})
export class EmployesPaie implements OnInit {
  private readonly service = inject(PaieService);
  private readonly auth = inject(AuthService);

  readonly contrats = CONTRATS;
  readonly modes = MODES_SALAIRE;
  readonly presenceActive = !!this.auth.utilisateur()?.modules.includes('PRESENCE');

  readonly employes = signal<EmployePaie[]>([]);
  readonly comptes = signal<ComptePaie[]>([]);
  readonly fiches = signal<FichePresenceLibre[]>([]);
  readonly recherche = signal('');
  readonly voirInactifs = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly enCours = signal(false);

  readonly edition = signal<EmployePaie | 'nouvel' | null>(null);
  formulaire: EmployePaieRequete = this.vide();
  readonly importOuvert = signal(false);
  readonly aImporter = signal<Set<number>>(new Set());

  readonly filtres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.employes().filter((e) => (this.voirInactifs() || e.actif)
      && (!q || [e.nomComplet, e.matricule, e.fonction, e.service, e.telephone].some((v) => v?.toLowerCase().includes(q))));
  });

  readonly masse = computed(() => this.employes().filter((e) => e.actif).reduce((t, e) => t + e.brutMensuel, 0));

  ngOnInit(): void {
    this.charger();
    this.service.comptes().subscribe({ next: (c) => this.comptes.set(c) });
    if (this.presenceActive) {
      this.service.fichesPresence().subscribe({ next: (f) => this.fiches.set(f), error: () => undefined });
    }
  }

  private charger(): void {
    this.service.employes().subscribe({
      next: (e) => this.employes.set(e),
      error: () => this.erreur.set('Chargement du personnel impossible.')
    });
  }

  libelleContrat(code: string): string {
    return this.contrats.find((c) => c.code === code)?.libelle ?? code;
  }

  libelleMode(code: string): string {
    return this.modes.find((m) => m.code === code)?.libelle ?? code;
  }

  nouvel(): void {
    this.formulaire = this.vide();
    this.erreurFormulaire.set(null);
    this.edition.set('nouvel');
  }

  modifier(e: EmployePaie): void {
    this.formulaire = {
      nom: e.nom, prenom: e.prenom ?? '', telephone: e.telephone ?? '', email: e.email ?? '', fonction: e.fonction ?? '',
      service: e.service ?? '', typeContrat: e.typeContrat, dateEmbauche: e.dateEmbauche ?? null, dateSortie: e.dateSortie ?? null,
      numeroCnss: e.numeroCnss ?? '', salaireBase: e.salaireBase, personnesACharge: e.personnesACharge,
      soumisCotisations: e.soumisCotisations, soumisIrpp: e.soumisIrpp, modePaiement: e.modePaiement,
      coordonneesPaiement: e.coordonneesPaiement ?? '', employePresenceId: e.employePresenceId ?? null,
      utilisateurId: e.utilisateurId ?? null, actif: e.actif, elements: e.elements.map((x) => ({ ...x }))
    };
    this.erreurFormulaire.set(null);
    this.edition.set(e);
  }

  ajouterElement(): void {
    this.formulaire.elements = [...this.formulaire.elements, { libelle: '', montant: 0, imposable: true, cotisable: true }];
  }

  retirerElement(x: ElementFixe): void {
    this.formulaire.elements = this.formulaire.elements.filter((e) => e !== x);
  }

  enregistrer(): void {
    const ed = this.edition();
    if (!ed || this.enCours()) {
      return;
    }
    const r: EmployePaieRequete = {
      ...this.formulaire,
      elements: this.formulaire.elements.filter((x) => x.libelle.trim() && x.montant > 0)
    };
    this.enCours.set(true);
    const appel = ed === 'nouvel' ? this.service.creerEmploye(r) : this.service.modifierEmploye(ed.id, r);
    appel.subscribe({
      next: () => {
        this.enCours.set(false);
        this.edition.set(null);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  basculerImport(id: number): void {
    const s = new Set(this.aImporter());
    if (!s.delete(id)) {
      s.add(id);
    }
    this.aImporter.set(s);
  }

  ouvrirImport(): void {
    this.aImporter.set(new Set(this.fiches().map((f) => f.id)));
    this.importOuvert.set(true);
  }

  importer(): void {
    this.enCours.set(true);
    this.service.importer([...this.aImporter()]).subscribe({
      next: () => {
        this.enCours.set(false);
        this.importOuvert.set(false);
        this.charger();
        this.service.fichesPresence().subscribe({ next: (f) => this.fiches.set(f) });
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Import impossible.');
      }
    });
  }

  private vide(): EmployePaieRequete {
    return {
      nom: '', prenom: '', telephone: '', email: '', fonction: '', service: '', typeContrat: 'CDI', dateEmbauche: null,
      dateSortie: null, numeroCnss: '', salaireBase: 0, personnesACharge: 0, soumisCotisations: true, soumisIrpp: true,
      modePaiement: 'ESPECES', coordonneesPaiement: '', employePresenceId: null, utilisateurId: null, actif: true, elements: []
    };
  }
}
