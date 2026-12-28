import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { LIBELLES_STATUT_RETRAIT, ResumeCompte } from '../../../core/models/comptes-speciaux';
import { IconeTrait } from '../../../shared/icone-trait';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { SelectRecherche } from '../../../shared/select-recherche';
import { ArgentCompte } from './argent-compte';
import { AssistantCompte } from './assistant-compte';
import { FicheCompte } from './fiche-compte';
import { FinanceursCompte } from './financeurs-compte';
import { ProduitsCompte } from './produits-compte';
import { RetraitsCompte } from './retraits-compte';
import { SuiviComptes } from './suivi-comptes';

/**
 * Comptes speciaux des produits finances par des associes. Chaque compte suit
 * l'argent d'un groupe de produits : apports des financeurs, cout d'achat des
 * ventes encaissees, stock repris ou rendu. La marge n'y passe pas.
 */
@Component({
  selector: 'app-comptes-speciaux-pdv',
  imports: [IconeTrait, RouterLink, SaisieNombre, DatePipe, DecimalPipe, FormsModule, Modale, SelectRecherche],
  providers: [ArgentCompte, AssistantCompte, FicheCompte, FinanceursCompte, ProduitsCompte, RetraitsCompte, SuiviComptes],
  templateUrl: './comptes-speciaux.html',
  styleUrl: './comptes-speciaux.scss'
})
export class ComptesSpeciauxPdv implements OnInit {
  readonly estAdmin = inject(AuthService).aRole('ADMIN');
  readonly argent = inject(ArgentCompte);
  readonly assistant = inject(AssistantCompte);
  readonly fiche = inject(FicheCompte);
  readonly financeurs = inject(FinanceursCompte);
  readonly produits = inject(ProduitsCompte);
  readonly retraits = inject(RetraitsCompte);
  readonly suivi = inject(SuiviComptes);

  /** Colonnes de calcul (attendu, ecart, part du capital) du tableau des financeurs. */
  readonly detailParts = signal(false);

  readonly libellesRetrait = LIBELLES_STATUT_RETRAIT;

  ngOnInit(): void {
    this.suivi.charger();
  }

  financeursTexte(c: ResumeCompte): string {
    if (!c.financeurs.length) {
      return 'Aucun financeur';
    }
    const total = c.financeurs.reduce((t, f) => t + f.tauxFinancement, 0);
    const texte = c.financeurs.map((f) => `${f.nom} ${f.tauxFinancement} %`).join(', ');
    return total < 100 ? `${texte}, entreprise ${Math.round((100 - total) * 100) / 100} %` : texte;
  }
}
