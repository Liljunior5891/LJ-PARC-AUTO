import { Injectable, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { EtatCopie } from '../../../core/models/examen';
import { EspaceEleveService, LotCopie } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { CopieOuverte } from './copie-ouverte';
import { MediasPassation } from './medias-passation';

/** Envoi au serveur de tout ce que l'appareil garde : reponses, incidents, codes, fichiers et remise. */
@Injectable()
export class EnvoiPassation {
  private readonly service = inject(EspaceEleveService);
  private readonly router = inject(Router);
  private readonly horsLigne = inject(ExamenHorsLigneService);
  private readonly copie = inject(CopieOuverte);
  private readonly illustrations = inject(MediasPassation);

  readonly envoiEnAttente = signal(false);
  private enSynchro = false;
  synchroPrevue?: ReturnType<typeof setTimeout>;

  /** Relit la copie au serveur (temps ajoute, deblocage) sans perdre ce qui n'est pas encore envoye. */
  rafraichirDepuisServeur(): void {
    if (!this.service.jeton || this.copie.copieId < 0) {
      return;
    }
    this.service.reprendre(this.copie.copieId).subscribe({
      next: (p) => {
        const decalage = new Date(p.maintenant).getTime() - Date.now();
        if (!this.copie.c) {
          this.copie.c = {
            passation: p, decalage, incidents: [], sorties: p.sorties, position: 0, tempsQuestions: {}, questionsCloses: [],
            verrouillee: p.statut === 'VERROUILLEE', remise: null, entree: false,
            reponses: Object.fromEntries(p.reponses.map((r) => [String(r.questionId),
              { valeur: r.valeur, reponduLe: r.reponduLe ?? p.maintenant, envoyee: true }]))
          };
          this.illustrations.chargerMedias(p);
        } else {
          this.copie.c.passation = { ...p, reponses: [] };
          this.copie.c.decalage = decalage;
          this.copie.c.sorties = Math.max(this.copie.c.sorties, p.sorties);
          if (!this.copie.aEnvoyer()) {
            this.copie.c.verrouillee = p.statut === 'VERROUILLEE';
          }
          // Reponses connues du serveur mais pas de l'appareil (autre appareil, cache vide).
          for (const r of p.reponses) {
            if (!this.copie.c.reponses[String(r.questionId)]) {
              this.copie.c.reponses[String(r.questionId)] = { valeur: r.valeur, reponduLe: r.reponduLe ?? p.maintenant, envoyee: true };
            }
          }
        }
        this.copie.garder();
        this.synchroniser();
      },
      error: (e) => {
        if (e?.status === 401) {
          this.copie.sessionExpiree.set(true);
        } else if (e?.status === 409 && !this.copie.c?.remise) {
          // Copie deja remise (par le serveur ou un surveillant).
          this.copie.terminer(false);
        } else if (!this.copie.c) {
          this.copie.erreur.set(e?.status === 0 ? 'Pas de connexion internet : impossible d\'ouvrir la copie.'
            : e?.error?.message ?? 'Copie introuvable.');
        }
      }
    });
  }

  prevoirSynchro(): void {
    clearTimeout(this.synchroPrevue);
    this.synchroPrevue = setTimeout(() => this.synchroniser(), 1500);
  }

  /** Ce qui attend d'etre envoye, dans la forme du serveur. */
  lot(): LotCopie {
    const c = this.copie.c!;
    const remise = c.remise;
    return {
      reponses: Object.entries(c.reponses).filter(([, r]) => !r.envoyee)
        .map(([id, r]) => ({ questionId: Number(id), valeur: r.valeur, reponduLe: r.reponduLe })),
      incidents: c.incidents.filter((i) => !i.envoye).map(({ cle, type, survenuLe, detail }) => ({ cle, type, survenuLe, detail })),
      remettre: !!remise, auto: remise?.auto ?? false, motif: remise?.motif,
      prolongations: (c.prolongations ?? []).filter((x) => !x.envoye).map((x) => x.code),
      recu: remise ? c.recu : undefined
    };
  }

  /**
   * Copie commencee sans reseau : le serveur la cree avec l'heure reelle de depart, puis elle
   * passe sous son vrai numero et s'envoie comme les autres.
   */
  private annoncer(): void {
    const c = this.copie.c;
    const h = c?.horsLigne;
    if (!c || !h || this.enSynchro || !this.service.jeton) {
      return;
    }
    this.enSynchro = true;
    this.service.demarrerHorsLigne(h.examenId, h.commenceeLe, h.preuve, h.codeAcces).subscribe({
      next: (p) => {
        this.enSynchro = false;
        this.copie.enLigne.set(true);
        const ancien = this.copie.copieId;
        this.copie.copieId = p.copieId;
        c.passation.copieId = p.copieId;
        h.annoncee = true;
        this.service.renommerCopie(c, ancien);
        this.router.navigate(['/eleve/passation', p.copieId], { replaceUrl: true });
        this.synchroniser();
      },
      error: (e) => {
        this.enSynchro = false;
        if (e?.status === 0) {
          this.copie.enLigne.set(false);
        } else if (e?.status === 401) {
          this.copie.sessionExpiree.set(true);
        } else {
          this.copie.erreur.set(e?.error?.message ?? 'Copie refusee par le serveur.');
        }
      }
    });
  }

  /** Photos et fichiers gardes sans reseau, envoyes avant le lot (le serveur exige une copie ouverte pour un fichier). */
  private async envoyerAttentes(): Promise<void> {
    const c = this.copie.c;
    if (!c) {
      return;
    }
    for (const a of await this.horsLigne.attentes(c.passation.examenId)) {
      try {
        if (a.type === 'FICHIER' && a.questionId) {
          await firstValueFrom(this.service.deposerFichier(this.copie.copieId, a.questionId, a.contenu, a.nom ?? 'fichier', a.le));
        } else {
          await firstValueFrom(this.service.envoyerPhoto(this.copie.copieId, a.contenu, a.le));
        }
        await this.horsLigne.retirerAttente(a.id!);
      } catch (e) {
        // Seul un refus definitif (trop tard, trop lourd, type refuse) retire le fichier de l'appareil ;
        // session expiree, maintenance, panne : il reste et repartira.
        if (![400, 409, 413, 415, 422].includes((e as { status?: number })?.status ?? 0)) {
          throw e;
        }
        await this.horsLigne.retirerAttente(a.id!);
      }
    }
  }

  /** Envoie tout ce qui attend : reponses, incidents, codes, remise. */
  synchroniser(): void {
    const c = this.copie.c;
    if (!c || this.enSynchro || !this.service.jeton || this.copie.terminee()) {
      return;
    }
    if (this.copie.copieId < 0) {
      this.envoiEnAttente.set(true);
      if (navigator.onLine) {
        this.annoncer();
      }
      return;
    }
    this.enSynchro = true;
    this.envoyerAttentes().then(() => {
      this.enSynchro = false;
      this.envoyerLot();
    }).catch(() => {
      this.enSynchro = false;
      this.copie.enLigne.set(false);
      this.envoiEnAttente.set(true);
    });
  }

  private envoyerLot(): void {
    const c = this.copie.c;
    if (!c || this.enSynchro || this.copie.terminee() || !this.copie.aEnvoyer()) {
      this.envoiEnAttente.set(!!c && this.copie.aEnvoyer());
      return;
    }
    const lot = this.lot();
    const reponses = lot.reponses;
    const incidents = lot.incidents;
    const codes = lot.prolongations ?? [];
    const remise = c.remise;
    this.enSynchro = true;
    this.envoiEnAttente.set(true);
    this.service.synchroniser(this.copie.copieId, lot).subscribe({
      next: (etat) => {
        this.enSynchro = false;
        this.copie.enLigne.set(true);
        (c.prolongations ?? []).forEach((x) => {
          if (codes.includes(x.code)) {
            x.envoye = true;
          }
        });
        for (const r of reponses) {
          const locale = c.reponses[String(r.questionId)];
          if (locale && locale.reponduLe === r.reponduLe) {
            locale.envoyee = true;
          }
        }
        const envoyees = new Set(incidents.map((i) => i.cle));
        c.incidents.forEach((i) => {
          if (envoyees.has(i.cle)) {
            i.envoye = true;
          }
        });
        // Les incidents deja envoyes ne servent plus a rien sur l'appareil.
        c.incidents = c.incidents.filter((i) => !i.envoye);
        this.appliquer(etat, remise !== null);
        this.envoiEnAttente.set(this.copie.aEnvoyer());
      },
      error: (e) => {
        this.enSynchro = false;
        if (e?.status === 401) {
          this.copie.sessionExpiree.set(true);
        } else if (e?.status === 0) {
          this.copie.enLigne.set(false);
        } else if (e?.status === 404 || e?.status === 409) {
          this.copie.erreur.set(e?.error?.message ?? 'Copie refusee par le serveur.');
        }
      }
    });
  }

  lireEtat(): void {
    if (!this.service.jeton || !this.copie.enLigne() || this.copie.copieId < 0) {
      return;
    }
    this.service.etat(this.copie.copieId).subscribe({
      next: (etat) => this.appliquer(etat, false),
      error: (e) => {
        if (e?.status === 0) {
          this.copie.enLigne.set(false);
        }
      }
    });
  }

  private appliquer(etat: EtatCopie, remiseEnvoyee: boolean): void {
    const c = this.copie.c;
    if (!c) {
      return;
    }
    // Prolongations reconnues sur l'appareil mais pas encore envoyees : le serveur ne les compte pas encore.
    const enAttente = (c.prolongations ?? []).filter((x) => !x.envoye && x.minutes).reduce((t, x) => t + x.minutes!, 0);
    c.passation.finPrevue = new Date(new Date(etat.finPrevue).getTime() + enAttente * 60000).toISOString();
    c.decalage = new Date(etat.maintenant).getTime() - Date.now();
    c.sorties = Math.max(c.sorties, etat.sorties);
    if (etat.statut === 'REMISE') {
      this.copie.garder();
      this.copie.terminer(etat.remiseTardive);
      return;
    }
    if (remiseEnvoyee && c.remise && !c.remise.auto && etat.statut === 'VERROUILLEE') {
      // Remise refusee tant que la copie est bloquee : l'eleve attend le surveillant.
      c.remise = null;
    }
    if (!this.copie.aEnvoyer() || etat.statut === 'VERROUILLEE') {
      c.verrouillee = etat.statut === 'VERROUILLEE';
    }
    if (etat.message) {
      this.copie.avertissement.set(etat.message);
    }
    this.copie.garder();
  }
}
