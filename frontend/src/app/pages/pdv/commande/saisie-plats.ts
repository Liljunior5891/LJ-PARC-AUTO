import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { switchMap } from 'rxjs';
import { ArticlePdv } from '../../../core/models/pdv';
import { GroupeOptions, LigneCommande, OptionChoisie } from '../../../core/models/restauration';
import { RestaurationService } from '../../../core/services/restauration.service';
import { CartePlats } from './carte-plats';
import { CommandeOuverte } from './commande-ouverte';

/** Les plats de la commande : ajout, quantite, retrait, options et consigne ; le premier ouvre la vente au comptoir. */
@Injectable()
export class SaisiePlats {
  private readonly service = inject(RestaurationService);
  private readonly router = inject(Router);
  private readonly carte = inject(CartePlats);
  private readonly courante = inject(CommandeOuverte);

  // Options et consigne : d'une ligne en attente, ou d'un plat pas encore ajoute (sans ligne)
  readonly ligneNote = signal<{ ligne?: LigneCommande; articleId: number; libelle: string } | null>(null);

  readonly options = signal<OptionChoisie[]>([]);
  note = '';
  clientComptoir = '';

  /** Quantite en attente d'envoi par article : la carte du plat affiche alors son compteur. */
  readonly quantitesAttente = computed(() => {
    const quantites = new Map<number, LigneCommande>();
    for (const l of this.courante.enAttente()) {
      // Un plat a options se compose a chaque ajout : pas de compteur, qui ne saurait pas laquelle augmenter.
      if (!l.consigne && this.carte.optionsDe(l.articleId).length === 0 && !quantites.has(l.articleId)) {
        quantites.set(l.articleId, l);
      }
    }
    return quantites;
  });

  ajouter(article: ArticlePdv): void {
    if (this.courante.salleFermee()) {
      this.courante.erreur.set('Caisse fermee : un gerant doit ouvrir la session avant toute commande.');
      return;
    }
    if (this.carte.optionsDe(article.id).length > 0) {
      this.composer({ articleId: article.id, libelle: article.nom });
      return;
    }
    this.poser(article.id);
  }

  private poser(articleId: number, note?: string, options?: OptionChoisie[]): void {
    const apres = () => {
      this.courante.information.set(null);
      this.ligneNote.set(null);
    };
    if (this.courante.id === 0) {
      this.ouvrirAuComptoir(articleId, note, options, apres);
      return;
    }
    this.courante.executer(this.service.ajouter(this.courante.id, articleId, 1, note, options), apres);
  }

  /** Premier article d'une vente au comptoir : la commande sans table nait avec lui. */
  private ouvrirAuComptoir(articleId: number, note: string | undefined, options: OptionChoisie[] | undefined, apres: () => void): void {
    if (this.courante.occupe()) {
      return;
    }
    const heure = new Date().toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    const libelle = this.clientComptoir.trim() || `Comptoir ${heure}`;
    this.courante.occupe.set(true);
    this.courante.erreur.set(null);
    let ouverte = 0;
    this.service
      .ouvrir({ libelle, sessionId: this.courante.session()?.id })
      .pipe(switchMap((c) => {
        ouverte = c.resume.id;
        return this.service.ajouter(ouverte, articleId, 1, note, options);
      }))
      .subscribe({
        next: (commande) => {
          this.courante.occupe.set(false);
          apres();
          void this.router.navigate(['/pdv/commandes', commande.resume.id], { replaceUrl: true });
        },
        error: (e) => {
          this.courante.occupe.set(false);
          const message = this.courante.message(e, 'Ouverture de la vente impossible.');
          if (!ouverte) {
            this.courante.erreur.set(message);
            return;
          }
          // La commande existe deja, l'article seul est refuse : on y reste, sinon chaque essai en ouvrirait une autre.
          void this.router.navigate(['/pdv/commandes', ouverte], { replaceUrl: true, state: { refus: message } });
        }
      });
  }

  changerQuantite(ligne: LigneCommande, quantite: number): void {
    if (!quantite || quantite <= 0) {
      this.retirer(ligne);
      return;
    }
    this.courante.executer(this.service.modifierLigne(this.courante.id, ligne.id, quantite, ligne.note));
  }

  retirer(ligne: LigneCommande): void {
    this.courante.executer(this.service.retirerLigne(this.courante.id, ligne.id));
  }

  ouvrirNote(ligne: LigneCommande): void {
    this.composer({ ligne, articleId: ligne.articleId, libelle: ligne.libelle });
  }

  private composer(plat: { ligne?: LigneCommande; articleId: number; libelle: string }): void {
    this.note = plat.ligne?.note ?? '';
    this.options.set(plat.ligne?.options ?? []);
    this.courante.erreur.set(null);
    this.ligneNote.set(plat);
  }

  estChoisie(g: GroupeOptions, libelle: string): boolean {
    return this.options().some((o) => o.groupeId === g.id && o.libelle === libelle);
  }

  /** Un toucher choisit, un second retire ; dans une cuisson, le nouveau choix remplace l'ancien. */
  basculerOption(g: GroupeOptions, choix: { libelle: string; prix: number }): void {
    const retiree = this.estChoisie(g, choix.libelle);
    this.options.update((liste) => [
      ...liste.filter((o) => o.groupeId !== g.id || (!g.choixUnique && o.libelle !== choix.libelle)),
      ...(retiree ? [] : [{ groupeId: g.id, libelle: choix.libelle, prix: choix.prix }])
    ]);
  }

  /** Prix du plat avec les options choisies. */
  prixCompose(): number {
    const plat = this.ligneNote();
    const prixOptions = (liste: OptionChoisie[]) => liste.reduce((s, o) => s + o.prix, 0);
    const base = plat?.ligne
      ? plat.ligne.prixUnitaire - prixOptions(plat.ligne.options ?? [])
      : this.carte.article(plat?.articleId ?? 0)?.prixVente ?? 0;
    return base + prixOptions(this.options());
  }

  ajouterConsigne(consigne: string): void {
    this.note = this.note ? `${this.note}, ${consigne}` : consigne;
  }

  enregistrerNote(): void {
    const plat = this.ligneNote();
    if (!plat) {
      return;
    }
    const note = this.note.trim() || undefined;
    const ligne = plat.ligne;
    if (!ligne) {
      this.poser(plat.articleId, note, this.options());
      return;
    }
    this.courante.executer(this.service.modifierLigne(this.courante.id, ligne.id, ligne.quantite, note, this.options()), () =>
      this.ligneNote.set(null)
    );
  }
}
