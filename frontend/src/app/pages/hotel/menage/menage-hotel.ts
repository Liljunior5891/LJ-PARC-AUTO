import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { ETATS_CHAMBRE, EtatChambre, EtatChambreMenage, TacheHotel, libelleEtat } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { Modale } from '../../../shared/modale';

/** Menage et maintenance : etat de chaque chambre et taches a faire. */
@Component({
  selector: 'app-menage-hotel',
  imports: [FormsModule, DatePipe, Modale],
  templateUrl: './menage-hotel.html',
  styleUrl: '../_hotel.scss'
})
export class MenageHotel implements OnInit {
  private readonly service = inject(HotelService);
  private readonly auth = inject(AuthService);
  readonly etats = ETATS_CHAMBRE;
  readonly libelleEtat = libelleEtat;
  readonly chambres = signal<EtatChambreMenage[]>([]);
  readonly taches = signal<TacheHotel[]>([]);
  readonly faites = signal(false);
  readonly filtre = signal<EtatChambre | ''>('');
  readonly erreur = signal<string | null>(null);
  readonly nouvelle = signal<number | null>(null);
  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');
  tache = { type: 'MENAGE' as 'MENAGE' | 'MAINTENANCE', description: '', assignee: '', horsService: false };

  readonly compte = computed(() => {
    const c: Partial<Record<EtatChambre, number>> = {};
    for (const x of this.chambres()) {
      c[x.etat] = (c[x.etat] ?? 0) + 1;
    }
    return c;
  });
  readonly visibles = computed(() => this.chambres().filter((c) => !this.filtre() || c.etat === this.filtre()));

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.service.menage().subscribe({ next: (l) => this.chambres.set(l), error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.') });
    this.service.taches(this.faites()).subscribe((l) => this.taches.set(l));
  }

  changer(c: EtatChambreMenage, etat: EtatChambre): void {
    this.erreur.set(null);
    this.service.changerEtat(c.id, etat).subscribe({ next: () => this.charger(), error: (e) => this.erreur.set(e?.error?.message ?? 'Changement refusé.') });
  }

  avancer(t: TacheHotel, statut: 'EN_COURS' | 'FAITE'): void {
    this.erreur.set(null);
    this.service.avancerTache(t.id, statut, t.assignee || this.auth.utilisateur()?.nomComplet || null).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Action refusée.')
    });
  }

  ouvrirTache(chambreId: number): void {
    this.tache = { type: 'MENAGE', description: '', assignee: '', horsService: false };
    this.erreur.set(null);
    this.nouvelle.set(chambreId);
  }

  creerTache(): void {
    const id = this.nouvelle();
    if (!id) {
      return;
    }
    this.service.creerTache({ chambreId: id, type: this.tache.type, description: this.tache.description || null,
      assignee: this.tache.assignee || null, horsService: this.tache.type === 'MAINTENANCE' && this.tache.horsService }).subscribe({
      next: () => { this.nouvelle.set(null); this.charger(); },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Création impossible.')
    });
  }

  numero(id: number | null): string {
    return this.chambres().find((c) => c.id === id)?.numero ?? '';
  }
}
