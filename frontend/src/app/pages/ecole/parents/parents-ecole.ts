import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { AccesParent, CompteParent } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { Modale } from '../../../shared/modale';

/** Comptes de l'espace parent : un par telephone saisi sur la fiche des enfants. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-parents-ecole',
  imports: [IconeTrait, FormsModule, Modale],
  templateUrl: './parents-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class ParentsEcole implements OnInit {
  private readonly service = inject(EcoleService);
  readonly admin = inject(AuthService).aRole('ADMIN');
  readonly liste = signal<CompteParent[]>([]);
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly acces = signal<AccesParent | null>(null);
  readonly lien = `${location.origin}/parent`;

  readonly filtree = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.liste().filter((p) => !q || p.telephone.includes(q) || (p.nom ?? '').toLowerCase().includes(q)
      || p.enfants.some((e) => e.toLowerCase().includes(q)));
  });
  readonly ouverts = computed(() => this.liste().filter((p) => p.compte && p.actif).length);

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.service.comptesParents().subscribe({ next: (l) => this.liste.set(l), error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.') });
  }

  ouvrir(p: CompteParent): void {
    if (p.compte && !window.confirm(`Donner un nouveau mot de passe au ${p.telephone} ? L'ancien ne marchera plus.`)) {
      return;
    }
    this.service.ouvrirParent(p.telephone).subscribe({
      next: (a) => {
        this.acces.set(a);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture impossible.')
    });
  }

  desactiver(p: CompteParent): void {
    if (window.confirm(`Fermer l'accès du ${p.telephone} à l'espace parent ?`)) {
      this.service.desactiverParent(p.telephone).subscribe(() => this.charger());
    }
  }
}
