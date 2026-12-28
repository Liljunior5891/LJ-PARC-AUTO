import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { CATEGORIES_DEPENSE, Depense, FournisseurParc, LIBELLES_STATUT_DEPENSE_PARC, MODES_PAIEMENT } from '../../core/models/finance';
import { CamionService } from '../../core/services/camion.service';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { DepenseService } from '../../core/services/depense.service';
import { FiltrePeriode } from '../../shared/filtre-periode';
import { FormulaireDepense } from '../../shared/formulaire-depense';
import { Modale } from '../../shared/modale';
import { Onglet, OngletsInclines } from '../../shared/onglets-inclines';
import { SaisieNombre } from '../../shared/saisie-nombre';
import { SuiteListe } from '../../shared/suite-liste';
import { CategoriesCharge } from './categories-charge';
import { FicheDepense } from './fiche-depense';
import { ListeDepenses } from './liste-depenses';
import { MessagesDepenses } from './messages-depenses';
import { ModelesRecurrents } from './modeles-recurrents';
import { MoisAPayer } from './mois-a-payer';
import { SyntheseDepenses } from './synthese-depenses';
import { ValidationDepenses } from './validation-depenses';

type IdOnglet = 'liste' | 'a-payer' | 'recurrentes' | 'a-valider' | 'categories';

/**
 * Depenses du parc : depenses des vehicules et charges generales, mois a payer
 * des depenses recurrentes, validation par l'administrateur et categories des
 * charges generales. Une depense s'annule avec un motif ; elle ne se supprime plus.
 */
@Component({
  selector: 'app-depenses',
  imports: [SaisieNombre, FiltrePeriode, SuiteListe, FormsModule, DecimalPipe, DatePipe, Modale, FormulaireDepense, OngletsInclines],
  providers: [CategoriesCharge, FicheDepense, ListeDepenses, MessagesDepenses, ModelesRecurrents, MoisAPayer, SyntheseDepenses, ValidationDepenses],
  templateUrl: './depenses.html',
  styleUrl: './depenses.scss'
})
export class Depenses implements OnInit {
  private readonly service = inject(DepenseService);
  private readonly charges = inject(ChargesParcService);
  private readonly camionService = inject(CamionService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  readonly categoriesCharges = inject(CategoriesCharge);
  readonly fiche = inject(FicheDepense);
  readonly liste = inject(ListeDepenses);
  readonly messages = inject(MessagesDepenses);
  readonly modeles = inject(ModelesRecurrents);
  readonly echeances = inject(MoisAPayer);
  readonly synthese = inject(SyntheseDepenses);
  readonly validation = inject(ValidationDepenses);

  readonly categories = CATEGORIES_DEPENSE;
  readonly modes = MODES_PAIEMENT;
  readonly libellesStatut = LIBELLES_STATUT_DEPENSE_PARC;
  readonly peutGerer = this.auth.peutGererParc();
  readonly estAdmin = this.auth.aRole('ADMIN');
  readonly onglet = signal<IdOnglet>('liste');

  readonly onglets = computed<Onglet[]>(() => [
    { id: 'liste', libelle: 'Depenses', icone: '🧾' },
    { id: 'a-payer', libelle: 'A payer ce mois', icone: '📅', compteur: this.echeances.aPayer().length || null },
    { id: 'recurrentes', libelle: 'Depenses recurrentes', icone: '🔁' },
    ...(this.estAdmin ? [
      { id: 'a-valider', libelle: 'A valider', icone: '⏳', compteur: this.validation.aValider().length || null },
      { id: 'categories', libelle: 'Categories et reglage', icone: '🏷' }
    ] : [])
  ]);

  readonly fournisseurs = signal<FournisseurParc[]>([]);
  readonly formulaireVisible = signal(false);

  /** Vehicule impose a la saisie quand on arrive de sa fiche pour une nouvelle depense. */
  camionImposeSaisie: number | null = null;

  ngOnInit(): void {
    const q = this.route.snapshot.queryParamMap;
    const camionId = q.get('camionId');
    if (camionId) {
      this.liste.camionId = Number(camionId);
      if (q.get('nouvelle') === 'true') {
        this.camionImposeSaisie = Number(camionId);
        this.formulaireVisible.set(true);
      }
    }
    if (q.get('aValider') && this.estAdmin) {
      this.onglet.set('a-valider');
    }
    this.liste.charger();
    this.echeances.chargerAPayer();
    if (this.estAdmin) {
      this.validation.chargerAValider();
    }
    this.camionService.lister({ actif: true, size: 200 }).subscribe({ next: (page) => this.synthese.camions.set(page.content) });
    this.categoriesCharges.chargerCategories();
    this.charges.fournisseurs().subscribe({ next: (f) => this.fournisseurs.set(f) });
    this.charges.reglages().subscribe({ next: (r) => this.validation.validationActive.set(r.validationDepenses) });
    this.service.natures().subscribe({ next: (n) => this.modeles.natures.set(n) });
  }

  changerOnglet(id: string): void {
    this.onglet.set(id as IdOnglet);
    this.messages.succes.set(null);
    this.messages.erreur.set(null);
    if (id === 'liste') {
      this.liste.charger();
    } else if (id === 'a-payer') {
      this.echeances.chargerAPayer();
    } else if (id === 'recurrentes') {
      this.modeles.chargerRecurrentes();
    } else if (id === 'a-valider') {
      this.validation.chargerAValider();
    } else {
      this.categoriesCharges.chargerCategories();
    }
  }

  basculerFormulaire(): void {
    this.formulaireVisible.update((visible) => !visible);
    this.messages.erreur.set(null);
    this.messages.succes.set(null);
  }

  /** Depense enregistree par le formulaire partage : on ferme et on recharge. */
  depenseEnregistree(depense: Depense): void {
    this.messages.succes.set(depense.statut === 'ATTENTE_ADMIN'
      ? `Depense ${depense.numero} enregistree : elle attend l'approbation de l'administrateur avant de compter.`
      : `Depense ${depense.numero} enregistree.`);
    this.formulaireVisible.set(false);
    this.liste.filtrer();
    this.echeances.chargerAPayer();
  }

  /** Couleur de la carte d'une categorie (memes teintes que les cartes du tableau de bord). */
  couleurCategorie(categorie: string): string {
    const couleurs: Record<string, string> = {
      CARBURANT: 'rouge', ENTRETIEN: 'bleu', PNEUS: 'violet', EXPLOITATION: 'vert', ADMINISTRATIF: 'bleu', PERSONNEL: 'violet',
      CHARGE_GENERALE: 'orange'
    };
    return couleurs[categorie] ?? 'calme';
  }

  enAttente(d: Depense): boolean {
    return d.statut === 'ATTENTE_ADMIN';
  }
}
