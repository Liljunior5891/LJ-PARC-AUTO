import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CompteLibre, Cours, Etablissement, Prof, StructureEtablissement } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { Modale } from '../../../shared/modale';
import { SelecteurEtablissement } from '../selecteur-etablissement';
import { IconeTrait } from '../../../shared/icone-trait';

/**
 * Professeurs : compte de connexion (profil Professeur), domaine et cours
 * (une matiere dans une classe). Les cours se choisissent par etablissement.
 */
@Component({
  selector: 'app-profs-examen',
  imports: [IconeTrait, FormsModule, Modale, SelecteurEtablissement],
  templateUrl: './profs-examen.html',
  styleUrl: './profs-examen.scss'
})
export class ProfsExamen {
  private readonly service = inject(ExamenService);

  readonly profs = signal<Prof[]>([]);
  readonly comptes = signal<CompteLibre[]>([]);
  readonly structure = signal<StructureEtablissement | null>(null);
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly edition = signal<Prof | 'nouveau' | null>(null);
  /** Cours coches, cle « classe:matiere », tous etablissements confondus. */
  readonly coches = signal<Set<string>>(new Set());

  f = { utilisateurId: null as number | null, email: '', nom: '', prenom: '', telephone: '', motDePasse: '', domaine: '', actif: true };

  readonly resume = computed(() => {
    const actifs = this.profs().filter((p) => p.actif);
    return { actifs: actifs.length, cours: actifs.reduce((t, p) => t + p.cours.length, 0),
      sansCours: actifs.filter((p) => !p.cours.length).length };
  });

  readonly filtres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.profs().filter((p) => !q || [p.nomComplet, p.email, p.domaine, ...p.cours.map((c) => c.matiere)]
      .some((v) => v?.toLowerCase().includes(q)));
  });

  constructor() {
    this.charger();
  }

  changer(e: Etablissement | null): void {
    this.structure.set(null);
    if (e) {
      this.service.structure(e.id).subscribe({ next: (s) => this.structure.set(s) });
    }
  }

  private charger(): void {
    this.service.profs().subscribe({
      next: (p) => this.profs.set(p),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
    this.service.comptesLibres().subscribe({ next: (c) => this.comptes.set(c) });
  }

  nouveau(): void {
    this.f = { utilisateurId: null, email: '', nom: '', prenom: '', telephone: '', motDePasse: '', domaine: '', actif: true };
    this.coches.set(new Set());
    this.erreurFormulaire.set(null);
    this.edition.set('nouveau');
  }

  modifier(p: Prof): void {
    this.f = { utilisateurId: p.utilisateurId, email: p.email ?? '', nom: p.nomComplet, prenom: '', telephone: p.telephone ?? '',
      motDePasse: '', domaine: p.domaine ?? '', actif: p.actif };
    this.coches.set(new Set(p.cours.map((c) => `${c.classeId}:${c.matiereId}`)));
    this.erreurFormulaire.set(null);
    this.edition.set(p);
  }

  cle(classeId: number, matiereId: number): string {
    return `${classeId}:${matiereId}`;
  }

  basculer(classeId: number, matiereId: number): void {
    const k = this.cle(classeId, matiereId);
    this.coches.update((s) => {
      const n = new Set(s);
      if (n.has(k)) {
        n.delete(k);
      } else {
        n.add(k);
      }
      return n;
    });
  }

  /** Cours coches dans les autres etablissements que celui affiche. */
  coursAilleurs(): number {
    const s = this.structure();
    const ici = new Set(s?.classes.map((c) => c.id) ?? []);
    return [...this.coches()].filter((k) => !ici.has(Number(k.split(':')[0]))).length;
  }

  enregistrer(): void {
    const ed = this.edition();
    if (!ed || this.enCours()) {
      return;
    }
    const cours: Cours[] = [...this.coches()].map((k) => {
      const [classeId, matiereId] = k.split(':').map(Number);
      return { classeId, matiereId };
    });
    this.enCours.set(true);
    const appel = ed === 'nouveau'
      ? this.service.creerProf({ ...this.f, cours })
      : this.service.modifierProf(ed.id, { domaine: this.f.domaine, actif: this.f.actif, cours });
    appel.subscribe({
      next: () => {
        this.enCours.set(false);
        this.edition.set(null);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }
}
