import { Injectable, computed, inject, signal } from '@angular/core';
import { CATEGORIES_DEPENSE, CategorieDepense, DepenseRecurrenteParc, DepenseRecurrenteParcRequete } from '../../core/models/finance';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { NaturesParCategorie } from '../../core/services/depense.service';
import { datesDePeriode } from '../../shared/periodes';
import { MessagesDepenses } from './messages-depenses';
import { MoisAPayer } from './mois-a-payer';

/** Les modeles de depenses recurrentes. */
@Injectable()
export class ModelesRecurrents {
  private readonly charges = inject(ChargesParcService);
  private readonly messages = inject(MessagesDepenses);
  private readonly echeances = inject(MoisAPayer);

  readonly natures = signal<NaturesParCategorie | null>(null);
  readonly recurrentes = signal<DepenseRecurrenteParc[]>([]);
  readonly modele = signal<DepenseRecurrenteParc | 'nouveau' | null>(null);
  fm = this.modeleVide();

  readonly naturesModele = computed(() => {
    const n = this.natures();
    if (!n) {
      return [] as { valeur: string; libelle: string; categorie: string }[];
    }
    return (Object.keys(n) as CategorieDepense[]).filter((c) => c !== 'CARBURANT')
      .flatMap((c) => n[c].map((x) => ({ ...x, categorie: CATEGORIES_DEPENSE.find((k) => k.valeur === c)?.libelle ?? c })));
  });

  chargerRecurrentes(): void {
    this.charges.recurrentes().subscribe({ next: (r) => this.recurrentes.set(r) });
  }

  ouvrirModele(m: DepenseRecurrenteParc | 'nouveau'): void {
    this.messages.erreurModale.set(null);
    this.fm = m === 'nouveau' ? this.modeleVide() : {
      generale: !m.camionId, libelle: m.libelle, camionId: m.camionId ?? null, sousCategorie: m.sousCategorie ?? null,
      categorieChargeId: m.categorieChargeId ?? null, fournisseurId: m.fournisseurId ?? null, montant: m.montant,
      jourEcheance: m.jourEcheance, modePaiement: m.modePaiement ?? null, debut: m.debut, fin: m.fin ?? '',
      actif: m.actif, note: m.note ?? ''
    };
    this.modele.set(m);
  }

  enregistrerModele(): void {
    const m = this.modele();
    const f = this.fm;
    const r: DepenseRecurrenteParcRequete = {
      libelle: f.libelle.trim(), camionId: f.generale ? null : f.camionId, sousCategorie: f.generale ? null : f.sousCategorie,
      categorieChargeId: f.generale ? f.categorieChargeId : null, fournisseurId: f.fournisseurId, montant: Number(f.montant),
      jourEcheance: Number(f.jourEcheance) || 1, modePaiement: (f.modePaiement || null) as never, debut: f.debut,
      fin: f.fin || null, actif: f.actif, note: f.note.trim() || undefined
    };
    this.charges.enregistrerRecurrente(m === 'nouveau' || m === null ? null : m.id, r).subscribe({
      next: (enregistre) => {
        this.modele.set(null);
        this.messages.succes.set(`${enregistre.libelle} enregistree : elle sera proposee chaque mois dans « A payer ».`);
        this.chargerRecurrentes();
        this.echeances.chargerAPayer();
      },
      error: (e) => this.messages.erreurModale.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimerModele(m: DepenseRecurrenteParc): void {
    this.charges.supprimerRecurrente(m.id).subscribe({
      next: () => {
        this.messages.succes.set(`${m.libelle} supprimee.`);
        this.chargerRecurrentes();
        this.echeances.chargerAPayer();
      },
      error: (e) => this.messages.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private modeleVide() {
    const mois = datesDePeriode('AUJOURDHUI').du.slice(0, 7);
    return {
      generale: true, libelle: '', camionId: null as number | null, sousCategorie: null as string | null,
      categorieChargeId: null as number | null, fournisseurId: null as number | null, montant: 0, jourEcheance: 5,
      modePaiement: null as string | null, debut: mois, fin: '', actif: true, note: ''
    };
  }
}
