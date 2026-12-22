import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CompteComptable, Ecriture, JOURNAUX, Journal, libelleJournal } from '../../../core/models/compta';
import { ComptaService } from '../../../core/services/compta.service';
import { enregistrerFichier } from '../../../core/services/rapport.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { Modale } from '../../../shared/modale';
import { datesDePeriode, dateIso } from '../../../shared/periodes';

interface LigneSaisie {
  compte: string;
  libelle: string;
  debit: number;
  credit: number;
}

/** Ecritures : celles des modules (automatiques) et les operations saisies a la main. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-ecritures-compta',
  imports: [IconeTrait, FormsModule, DecimalPipe, DatePipe, Modale, ChampMontant, FiltrePeriode],
  templateUrl: './ecritures-compta.html',
  styleUrl: '../_compta.scss'
})
export class EcrituresCompta implements OnInit {
  private readonly service = inject(ComptaService);

  readonly journaux = JOURNAUX;
  readonly libelleJournal = libelleJournal;
  readonly ecritures = signal<Ecriture[]>([]);
  readonly comptes = signal<CompteComptable[]>([]);
  readonly ouverte = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly formulaireOuvert = signal(false);

  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  journal = '';
  recherche = '';

  formulaire = this.vide();
  readonly lignes = signal<LigneSaisie[]>([]);
  readonly totaux = computed(() => {
    const l = this.lignes();
    const debit = l.reduce((s, x) => s + (Number(x.debit) || 0), 0);
    const credit = l.reduce((s, x) => s + (Number(x.credit) || 0), 0);
    return { debit, credit, ecart: Math.round((debit - credit) * 100) / 100 };
  });
  readonly comptesActifs = computed(() => this.comptes().filter((c) => c.actif));

  readonly resume = computed(() => {
    const e = this.ecritures();
    return {
      nombre: e.length,
      total: e.reduce((s, x) => s + x.total, 0),
      automatiques: e.filter((x) => x.automatique).length
    };
  });

  ngOnInit(): void {
    this.charger();
    this.service.plan().subscribe({ next: (c) => this.comptes.set(c) });
  }

  charger(): void {
    this.erreur.set(null);
    this.service.ecritures({ du: this.du, au: this.au, journal: this.journal, q: this.recherche.trim() }).subscribe({
      next: (e) => this.ecritures.set(e),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement des ecritures impossible.')
    });
  }

  basculer(e: Ecriture): void {
    this.ouverte.set(this.ouverte() === e.id ? null : e.id);
  }

  nouvelle(): void {
    this.formulaire = this.vide();
    this.lignes.set([this.ligneVide(), this.ligneVide()]);
    this.erreurFormulaire.set(null);
    this.formulaireOuvert.set(true);
  }

  ajouterLigne(): void {
    const ecart = this.totaux().ecart;
    const l = this.ligneVide();
    // La nouvelle ligne propose le montant qui equilibre l'ecriture.
    if (ecart > 0) {
      l.credit = ecart;
    } else if (ecart < 0) {
      l.debit = -ecart;
    }
    this.lignes.update((x) => [...x, l]);
  }

  retirerLigne(i: number): void {
    this.lignes.update((x) => x.filter((_, j) => j !== i));
  }

  rafraichir(): void {
    this.lignes.update((x) => [...x]);
  }

  enregistrer(): void {
    if (this.enCours()) {
      return;
    }
    const lignes = this.lignes().filter((l) => l.compte && ((Number(l.debit) || 0) > 0 || (Number(l.credit) || 0) > 0));
    if (lignes.length < 2 || this.totaux().ecart !== 0) {
      this.erreurFormulaire.set('Il faut au moins deux lignes et autant au debit qu\'au credit.');
      return;
    }
    this.enCours.set(true);
    this.service.saisir({
      journal: this.formulaire.journal,
      date: this.formulaire.date,
      libelle: this.formulaire.libelle.trim(),
      piece: this.formulaire.piece.trim() || null,
      lignes: lignes.map((l) => ({ compte: l.compte, libelle: l.libelle.trim() || null, debit: Number(l.debit) || 0, credit: Number(l.credit) || 0 }))
    }).subscribe({
      next: (e) => {
        this.enCours.set(false);
        this.formulaireOuvert.set(false);
        this.succes.set(`Ecriture ${e.numero} enregistree.`);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  extourner(e: Ecriture): void {
    this.service.extourner(e.id, dateIso(new Date())).subscribe({
      next: (x) => {
        this.succes.set(`Extourne ${x.numero} passee.`);
        this.charger();
      },
      error: (x) => this.erreur.set(x?.error?.message ?? 'Extourne impossible.')
    });
  }

  rattraper(): void {
    if (this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.succes.set(null);
    this.service.rattraper(this.du, this.au).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.succes.set(r.nombre ? `${r.nombre} ecriture(s) ajoutee(s) depuis les modules.` : 'Tout est deja comptabilise sur la periode.');
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Rattrapage impossible.');
      }
    });
  }

  exporter(format: 'xlsx' | 'pdf'): void {
    this.service.exporter('journal', format, { du: this.du, au: this.au, journal: this.journal }).subscribe({
      next: (f) => enregistrerFichier(f),
      error: () => this.erreur.set('Export impossible.')
    });
  }

  private vide() {
    return { journal: 'OD' as Journal, date: dateIso(new Date()), libelle: '', piece: '' };
  }

  private ligneVide(): LigneSaisie {
    return { compte: '', libelle: '', debit: 0, credit: 0 };
  }
}
