import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CompteComptable, MouvementRapprochement, SoldeCompte } from '../../../core/models/compta';
import { ComptaService } from '../../../core/services/compta.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { datesDePeriode } from '../../../shared/periodes';

/** Rapprochement bancaire : pointer les mouvements presents sur le releve et comparer les soldes. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-rapprochement-compta',
  imports: [IconeTrait, FormsModule, DecimalPipe, DatePipe, ChampMontant, FiltrePeriode],
  templateUrl: './rapprochement-compta.html',
  styleUrl: '../_compta.scss'
})
export class RapprochementCompta implements OnInit {
  private readonly service = inject(ComptaService);

  readonly comptes = signal<CompteComptable[]>([]);
  readonly mouvements = signal<MouvementRapprochement[]>([]);
  readonly solde = signal<SoldeCompte | null>(null);
  readonly choisis = signal<Set<number>>(new Set());
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  compte = '5211';
  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  soldeReleve = 0;
  dateReleve = datesDePeriode('CE_MOIS').au;

  readonly tresorerie = computed(() => this.comptes().filter((c) => c.numero.startsWith('5') && c.actif));
  readonly nonPointes = computed(() => this.mouvements().filter((m) => !m.rapprocheLe));

  ngOnInit(): void {
    this.service.plan().subscribe({ next: (c) => this.comptes.set(c) });
    this.charger();
  }

  charger(): void {
    this.erreur.set(null);
    this.choisis.set(new Set());
    this.service.rapprochement({ compte: this.compte, du: this.du, au: this.au }).subscribe({
      next: (m) => this.mouvements.set(m),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
    this.service.solde(this.compte, this.dateReleve || this.au).subscribe({ next: (s) => this.solde.set(s) });
  }

  basculer(m: MouvementRapprochement): void {
    const s = new Set(this.choisis());
    if (s.has(m.id)) {
      s.delete(m.id);
    } else {
      s.add(m.id);
    }
    this.choisis.set(s);
  }

  ecart(): number {
    const s = this.solde();
    return s ? Math.round(((Number(this.soldeReleve) || 0) - s.soldePointe) * 100) / 100 : 0;
  }

  pointer(depointer = false): void {
    const ids = [...this.choisis()];
    if (!ids.length) {
      return;
    }
    this.service.pointer(ids, depointer ? null : this.dateReleve).subscribe({
      next: (r) => {
        this.succes.set(depointer ? `${r.nombre} mouvement(s) dépointé(s).` : `${r.nombre} mouvement(s) pointé(s) au relevé du ${this.dateReleve}.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Pointage impossible.')
    });
  }
}
