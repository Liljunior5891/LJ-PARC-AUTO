import { Component, computed, inject, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { CodeModule } from '../../core/models/models';
import { GUIDE_AGENCES } from './contenu/agences';
import { GUIDE_MARKETPLACE } from './contenu/marketplace';
import { GUIDE_PARC } from './contenu/parc';
import { GUIDE_PDV } from './contenu/pdv';
import { GUIDE_PRESENCE } from './contenu/presence';
import { Chapitre, GuideModule } from './contenu/types';

/** Guides rediges, un par module ; les autres modules viendront sur le meme modele. */
const GUIDES: GuideModule[] = [GUIDE_PARC, GUIDE_PDV, GUIDE_AGENCES, GUIDE_PRESENCE, GUIDE_MARKETPLACE];

/**
 * Guide d'utilisation, ouvert depuis le menu de l'avatar : pour chaque module
 * de l'entreprise que l'utilisateur peut ouvrir, les seuls chapitres de ses profils.
 */
@Component({
  selector: 'app-guide',
  templateUrl: './guide.html',
  styleUrl: './guide.scss'
})
export class Guide {
  private readonly auth = inject(AuthService);

  readonly guides = computed(() => GUIDES
    .filter((g) => this.auth.peutUtiliser(g.module))
    .map((g) => {
      const variante = this.auth.variante(g.module) ?? '';
      const pourMoi = (v?: string[]) => !v || v.includes(variante);
      const chapitres = g.chapitres
        .filter((c) => this.auth.aRole(...c.profils) && pourMoi(c.variantes))
          .filter((c) => !c.avecUnDesModules || c.avecUnDesModules.some((m) => this.auth.aModule(m)))
          .filter((c) => !c.sansModules?.some((m) => this.auth.aModule(m)))
        .map((c) => ({ ...c, rubriques: c.rubriques.filter((r) => pourMoi(r.variantes)) }));
      return { ...g, chapitres };
    })
    .filter((g) => g.chapitres.length));

  private readonly choisi = signal<CodeModule | null>(null);
  readonly guide = computed(() => this.guides().find((g) => g.module === this.choisi()) ?? this.guides()[0]);

  choisir(module: CodeModule): void {
    this.choisi.set(module);
    window.scrollTo({ top: 0 });
  }

  aller(chapitre: Chapitre): void {
    document.getElementById('guide-' + chapitre.id)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
}
