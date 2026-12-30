import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../core/auth/auth.service';
import { ClientPdv, EtatRetour, LigneRetournable, RetourClient, VenteRetournable } from '../core/models/materiaux';
import { MateriauxService } from '../core/services/materiaux.service';
import { Modale } from './modale';
import { SaisieNombre } from './saisie-nombre';

/**
 * Fenetre de saisie d'un retour de marchandise (Commerce general), ouverte depuis
 * la page des retours ou depuis la caisse. Le caissier retrouve la vente par son
 * numero, indique ce qui est rendu et dans quel etat ; le gerant ou l'administrateur
 * qui saisit lui-meme le retour le voit valide des l'enregistrement.
 */
@Component({
  selector: 'app-saisie-retour-pdv',
  imports: [SaisieNombre, FormsModule, DecimalPipe, DatePipe, Modale],
  templateUrl: './saisie-retour-pdv.html',
  styleUrl: './saisie-retour-pdv.scss'
})
export class SaisieRetourPdv implements OnInit {
  private readonly service = inject(MateriauxService);
  private readonly auth = inject(AuthService);
  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');

  /** Numero de vente a chercher des l'ouverture (facultatif). */
  readonly numeroInitial = input<string | null>(null);
  readonly enregistre = output<RetourClient>();
  readonly ferme = output<void>();

  numeroVente = '';
  readonly vente = signal<VenteRetournable | null>(null);
  readonly quantites = signal<Record<string, number | null>>({});
  readonly etats = signal<Record<string, EtatRetour>>({});
  readonly motif = signal('');
  readonly erreurSaisie = signal<string | null>(null);
  readonly enCours = signal(false);
  // Fiche du client quand la vente n'en a pas
  rechercheClient = '';
  readonly clientsTrouves = signal<ClientPdv[]>([]);
  readonly client = signal<ClientPdv | null>(null);

  /** Une ligne livree en partie est proposee deux fois : la part recue et la part a livrer. */
  readonly cle = (l: LigneRetournable) => `${l.ligneId}${l.nonLivre ? '-non-livre' : ''}`;

  /** Valeur du retour saisi, aux prix reellement payes. */
  readonly valeur = computed(() => {
    const v = this.vente();
    if (!v) {
      return 0;
    }
    return Math.round(v.lignes.reduce((s, l) => s + (this.quantites()[this.cle(l)] ?? 0) * l.prixNet, 0));
  });
  readonly deduit = computed(() => Math.min(this.valeur(), Math.max(0, this.vente()?.resteDu ?? 0)));
  readonly avoir = computed(() => this.valeur() - this.deduit());

  readonly saisieValide = computed(() => {
    const v = this.vente();
    if (!v || v.horsDelai || !this.motif().trim()) {
      return false;
    }
    if (!v.clientId && !this.client()) {
      return false;
    }
    const q = v.lignes.map((l) => this.quantites()[this.cle(l)] ?? 0);
    return q.some((x) => x > 0) && v.lignes.every((l, i) => q[i] >= 0 && q[i] <= l.retournable);
  });

  ngOnInit(): void {
    const numero = this.numeroInitial();
    if (numero) {
      this.numeroVente = numero;
      this.chercherVente();
    }
  }

  chercherVente(): void {
    const numero = this.numeroVente.trim();
    if (!numero) {
      return;
    }
    this.erreurSaisie.set(null);
    this.service.venteRetournable(numero).subscribe({
      next: (v) => {
        this.vente.set(v);
        this.quantites.set({});
        this.etats.set(Object.fromEntries(v.lignes.map((l) => [this.cle(l), 'BON' as EtatRetour])));
      },
      error: (e) => {
        this.vente.set(null);
        this.erreurSaisie.set(e?.error?.message ?? 'Vente introuvable.');
      }
    });
  }

  changerQuantite(cle: string, valeur: number | null): void {
    this.quantites.update((q) => ({ ...q, [cle]: valeur }));
  }

  changerEtat(cle: string, etat: EtatRetour): void {
    this.etats.update((e) => ({ ...e, [cle]: etat }));
  }

  chercherClients(): void {
    const q = this.rechercheClient.trim();
    if (q.length < 2) {
      this.clientsTrouves.set([]);
      return;
    }
    this.service.chercherClients(q).subscribe({ next: (c) => this.clientsTrouves.set(c) });
  }

  choisirClient(c: ClientPdv): void {
    this.client.set(c);
    this.clientsTrouves.set([]);
    this.rechercheClient = c.nom;
  }

  enregistrer(): void {
    const v = this.vente();
    if (!v || !this.saisieValide() || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreurSaisie.set(null);
    this.service.creerRetour({
      venteId: v.venteId,
      clientId: v.clientId ? null : this.client()?.id ?? null,
      motif: this.motif().trim(),
      lignes: v.lignes
        .filter((l) => (this.quantites()[this.cle(l)] ?? 0) > 0)
        .map((l) => ({ ligneId: l.ligneId, quantite: this.quantites()[this.cle(l)]!, etat: this.etats()[this.cle(l)] ?? 'BON', nonLivre: !!l.nonLivre }))
    }).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.enregistre.emit(r);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurSaisie.set(e?.error?.message ?? 'Enregistrement du retour impossible.');
      }
    });
  }
}
