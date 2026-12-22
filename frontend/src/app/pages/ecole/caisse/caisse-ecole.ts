import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { MODES_ECOLE, PaiementScolarite } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { datesDePeriode } from '../../../shared/periodes';
import { imprimerRecu } from '../../../shared/documents-ecole';
import { ContexteEcole } from '../contexte-ecole';

/** Encaissements de scolarite d'une periode, par mode de paiement. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-caisse-ecole',
  imports: [IconeTrait, DecimalPipe, DatePipe, FiltrePeriode],
  templateUrl: './caisse-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class CaisseEcole implements OnInit {
  private readonly service = inject(EcoleService);
  private readonly ctx = inject(ContexteEcole);
  readonly liste = signal<PaiementScolarite[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly libelleMode = (m: string) => MODES_ECOLE.find((x) => x.code === m)?.libelle ?? m;
  du = '';
  au = '';

  readonly valides = computed(() => this.liste().filter((p) => p.statut === 'VALIDE'));
  readonly parMode = computed(() => {
    const t: Record<string, number> = { ESPECES: 0, MOBILE_MONEY: 0, VIREMENT: 0, CHEQUE: 0 };
    this.valides().forEach((p) => (t[p.mode] += p.montant));
    return t;
  });
  readonly total = computed(() => this.valides().reduce((s, p) => s + p.montant, 0));

  ngOnInit(): void {
    const p = datesDePeriode('CE_MOIS');
    this.du = p.du;
    this.au = p.au;
    this.charger();
  }

  charger(): void {
    this.service.journal(this.du, this.au).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  imprimer(p: PaiementScolarite): void {
    imprimerRecu(p, null, this.ctx.etablissement()?.nom ?? null);
  }
}
