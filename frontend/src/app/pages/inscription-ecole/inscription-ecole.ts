import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { environment } from '../../../environments/environment';
import { EspaceParentService, PagePreinscription } from '../../core/services/espace-parent.service';

const PIECES_MAX = 5;
const TAILLE_MAX = 5 * 1024 * 1024;

/** Page publique de preinscription (/inscription-ecole/:code), sans compte. */
@Component({
  selector: 'app-inscription-ecole',
  imports: [FormsModule],
  templateUrl: './inscription-ecole.html',
  styleUrls: ['../eleve/_eleve.scss', './inscription-ecole.scss']
})
export class InscriptionEcole implements OnInit {
  private readonly service = inject(EspaceParentService);
  private readonly code = inject(ActivatedRoute).snapshot.paramMap.get('code') ?? '';
  readonly logo = `${environment.apiUrl}/public/ecole/etablissements/${encodeURIComponent(this.code)}/logo`;
  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');
  readonly page = signal<PagePreinscription | null>(null);
  readonly introuvable = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly recue = signal<{ numero: string; etablissement: string } | null>(null);
  readonly pieces = signal<File[]>([]);
  d = this.vide();

  private vide() {
    return { nom: '', prenom: '', sexe: '', dateNaissance: '', classeId: null as number | null, ecoleOrigine: '', nomParent: '', telephoneParent: '', message: '' };
  }

  ngOnInit(): void {
    this.service.preinscription(this.code).subscribe({ next: (p) => this.page.set(p), error: () => this.introuvable.set(true) });
  }

  joindre(champ: HTMLInputElement): void {
    const choisis = [...(champ.files ?? [])];
    champ.value = '';
    this.erreur.set(null);
    const refuse = choisis.find((f) => f.size > TAILLE_MAX || !/\.(pdf|jpe?g|png)$/i.test(f.name));
    if (refuse) {
      this.erreur.set(`${refuse.name} : envoyez un PDF, un JPG ou un PNG de 5 Mo au plus.`);
      return;
    }
    const toutes = [...this.pieces(), ...choisis];
    if (toutes.length > PIECES_MAX) {
      this.erreur.set(`${PIECES_MAX} fichiers au plus.`);
    }
    this.pieces.set(toutes.slice(0, PIECES_MAX));
  }

  retirer(i: number): void {
    this.pieces.update((l) => l.filter((_, j) => j !== i));
  }

  valide(): boolean {
    const d = this.d;
    return !!(d.nom.trim() && d.prenom.trim() && d.sexe && d.dateNaissance && d.classeId && d.nomParent.trim())
      && d.telephoneParent.replace(/\D/g, '').length >= 8;
  }

  envoyer(): void {
    if (!this.valide() || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.deposerPreinscription(this.code, { ...this.d, ecoleOrigine: this.d.ecoleOrigine.trim() || null, message: this.d.message.trim() || null }, this.pieces()).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.recue.set(r);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? "Envoi impossible : vérifiez votre connexion et réessayez.");
      }
    });
  }

  /** Meme parent, autre enfant. */
  recommencer(): void {
    this.d = { ...this.vide(), nomParent: this.d.nomParent, telephoneParent: this.d.telephoneParent };
    this.pieces.set([]);
    this.recue.set(null);
  }
}
