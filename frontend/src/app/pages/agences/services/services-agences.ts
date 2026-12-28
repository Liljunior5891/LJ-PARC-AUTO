import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { VALIDATION_FORMULAIRE } from '../../../shared/validation-formulaire';
import { CompteVirtuel, NatureOperation, ReseauFinancier, ServiceFinancier, TypeOperation } from '../../../core/models/agences';
import { DroitsAgencesService } from '../../../core/services/droits-agences.service';
import { CatalogueAgencesService } from '../../../core/services/catalogue-agences.service';
import { LogoService } from '../../../shared/logo-service';
import { Modale } from '../../../shared/modale';
import { reduirePhoto } from '../../../shared/photo-article';

type Edition =
  | { genre: 'service'; id: number | null }
  | { genre: 'reseau'; id: number | null; service: ServiceFinancier }
  | { genre: 'type'; id: number | null; service: ServiceFinancier; reseau: ReseauFinancier | null };

interface CarteCatalogue {
  cle: string;
  service: ServiceFinancier;
  /** Renseigne pour la carte individuelle d'un reseau du service. */
  reseau: ReseauFinancier | null;
}

/**
 * Catalogue des services proposes au guichet : services ranges par categorie,
 * reseaux d'un meme service (Western Union, MoneyGram...) et types d'operation
 * avec leur regle de mouvement. Tout se change ici, sans developpement ; rien
 * ne se supprime, un element desactive disparait seulement de la saisie.
 */
interface ModeleOperation {
  libelle: string;
  effetCash: number;
  compteVirtuel: CompteVirtuel;
  effetVirtuel: number;
  nature: NatureOperation;
}

@Component({
  selector: 'app-services-agences',
  imports: [...VALIDATION_FORMULAIRE, FormsModule, NgTemplateOutlet, LogoService, Modale],
  templateUrl: './services-agences.html',
  styleUrl: './services-agences.scss'
})
export class ServicesAgences implements OnInit {
  private readonly serviceDroits = inject(DroitsAgencesService);
  private readonly serviceCatalogue = inject(CatalogueAgencesService);

  readonly services = signal<ServiceFinancier[]>([]);
  readonly categories = signal<string[]>([]);
  readonly chargement = signal(true);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly modifiable = signal(false);

  /** Services regroupes par categorie, dans l'ordre du catalogue. */
  readonly parCategorie = computed(() => {
    const groupes = new Map<string, ServiceFinancier[]>();
    for (const s of this.services()) {
      groupes.set(s.categorie, [...(groupes.get(s.categorie) ?? []), s]);
    }
    return [...groupes.entries()].map(([categorie, services]) => ({ categorie, services }));
  });

  /** Categorie retenue par les puces de filtre ; null = toutes. */
  readonly filtreCategorie = signal<string | null>(null);

  /**
   * Cartes affichees a la suite (rangees par categorie) dans une seule grille en
   * colonnes : plus de trou a droite quand une categorie n'a qu'un service.
   */
  readonly servicesAffiches = computed(() => {
    const filtre = this.filtreCategorie();
    return this.parCategorie()
      .filter((g) => !filtre || g.categorie === filtre)
      .flatMap((g) => g.services);
  });

  /**
   * Cartes de la grille : chaque service, suivi d'une carte par reseau
   * (Ria, Kori... de Rapid Transfer) avec ses operations propres et les communes.
   */
  readonly cartes = computed<CarteCatalogue[]>(() =>
    this.servicesAffiches().flatMap((s) => [
      { cle: 's' + s.id, service: s, reseau: null },
      ...s.reseaux.map((r) => ({ cle: 'r' + r.id, service: s, reseau: r }))
    ])
  );

  readonly edition = signal<Edition | null>(null);
  formService = { nom: '', categorie: '', actif: true, commissionDifferee: false, logo: '' };
  formReseau = { nom: '', actif: true, logo: '' };
  formType: { libelle: string; effetCash: number; effetVirtuel: number; compteVirtuel: CompteVirtuel; nature: NatureOperation; actif: boolean } =
    { libelle: '', effetCash: 1, effetVirtuel: -1, compteVirtuel: 'FLOAT', nature: 'TRANSIT', actif: true };

  ngOnInit(): void {
    this.serviceDroits.chargerMoi().subscribe({ next: (m) => this.modifiable.set(m.permissions.includes('PARAMETRAGE')) });
    this.charger();
  }

  charger(): void {
    this.serviceCatalogue.catalogue().subscribe({
      next: (s) => {
        this.services.set(s);
        this.chargement.set(false);
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(this.message(e, 'Chargement du catalogue impossible.'));
      }
    });
    this.serviceCatalogue.categories().subscribe({ next: (c) => this.categories.set(c) });
  }

  // ------------------------------------------------------------- ouverture
  nouveauService(): void {
    this.formService = { nom: '', categorie: '', actif: true, commissionDifferee: false, logo: '' };
    this.ouvrir({ genre: 'service', id: null });
  }

  modifierService(s: ServiceFinancier): void {
    this.formService = { nom: s.nom, categorie: s.categorie, actif: s.actif, commissionDifferee: s.commissionDifferee, logo: s.logo ?? '' };
    this.ouvrir({ genre: 'service', id: s.id });
  }

  nouveauReseau(s: ServiceFinancier): void {
    this.formReseau = { nom: '', actif: true, logo: '' };
    this.ouvrir({ genre: 'reseau', id: null, service: s });
  }

  modifierReseau(s: ServiceFinancier, r: ReseauFinancier): void {
    this.formReseau = { nom: r.nom, actif: r.actif, logo: r.logo ?? '' };
    this.ouvrir({ genre: 'reseau', id: r.id, service: s });
  }

  /** Operations d'une carte : celles communes au service, plus celles propres au reseau de la carte. */
  typesCarte(s: ServiceFinancier, r: ReseauFinancier | null): TypeOperation[] {
    return s.types.filter((t) => !t.reseauId || (r !== null && t.reseauId === r.id));
  }

  nouveauType(s: ServiceFinancier, r: ReseauFinancier | null = null): void {
    this.formType = { libelle: '', effetCash: 1, effetVirtuel: -1, compteVirtuel: 'FLOAT', nature: 'TRANSIT', actif: true };
    this.ouvrir({ genre: 'type', id: null, service: s, reseau: r });
  }

  modifierType(s: ServiceFinancier, t: TypeOperation): void {
    this.formType = {
      libelle: t.libelle, effetCash: t.effetCash, effetVirtuel: t.effetVirtuel, compteVirtuel: t.compteVirtuel,
      nature: t.nature, actif: t.actif
    };
    this.ouvrir({ genre: 'type', id: t.id, service: s, reseau: s.reseaux.find((r) => r.id === t.reseauId) ?? null });
  }

  private ouvrir(e: Edition): void {
    this.erreurFormulaire.set(null);
    this.succes.set(null);
    this.edition.set(e);
  }

  /** Sans compte electronique, le virtuel ne bouge pas ; avec, il doit bouger. */
  /** Modeles proposes a la creation : ils remplissent la regle, qui reste modifiable. */
  readonly modeles: ModeleOperation[] = [
    { libelle: 'Dépôt', effetCash: 1, compteVirtuel: 'FLOAT', effetVirtuel: -1, nature: 'TRANSIT' },
    { libelle: 'Retrait', effetCash: -1, compteVirtuel: 'FLOAT', effetVirtuel: 1, nature: 'TRANSIT' },
    { libelle: 'Vente de carte', effetCash: 1, compteVirtuel: 'RECHARGE', effetVirtuel: -1, nature: 'VENTE_CARTE' }
  ];

  appliquerModele(m: ModeleOperation): void {
    const libelleModele = this.modeles.some((x) => x.libelle === this.formType.libelle.trim());
    this.formType = {
      ...this.formType,
      libelle: !this.formType.libelle.trim() || libelleModele ? m.libelle : this.formType.libelle,
      effetCash: m.effetCash, compteVirtuel: m.compteVirtuel, effetVirtuel: m.effetVirtuel, nature: m.nature
    };
  }

  modeleChoisi(m: ModeleOperation): boolean {
    const f = this.formType;
    return f.effetCash === m.effetCash && f.compteVirtuel === m.compteVirtuel && f.effetVirtuel === m.effetVirtuel
      && f.nature === m.nature && f.libelle.trim() === m.libelle;
  }

  /** Montant de l'apercu pour 100 000 F, selon le sens. */
  montantExemple(effet: number): string {
    return effet > 0 ? '+100 000 F' : effet < 0 ? '−100 000 F' : 'Inchangé';
  }

  changerCompte(compte: CompteVirtuel): void {
    this.formType.compteVirtuel = compte;
    if (compte === 'AUCUN') {
      this.formType.effetVirtuel = 0;
    } else if (this.formType.effetVirtuel === 0) {
      this.formType.effetVirtuel = this.formType.effetCash > 0 ? -1 : 1;
    }
  }

  titre(e: Edition): string {
    switch (e.genre) {
      case 'service':
        return e.id ? 'Modifier le service' : 'Nouveau service';
      case 'reseau':
        return (e.id ? 'Modifier un réseau de ' : 'Nouveau réseau pour ') + e.service.nom;
      case 'type':
        return (e.id ? 'Modifier une opération de ' : 'Nouvelle opération pour ')
          + (e.reseau ? `${e.reseau.nom} (${e.service.nom})` : e.service.nom);
    }
  }

  /** Logo choisi : reduit a 160 pixels dans le navigateur avant l'envoi. */
  choisirLogo(evenement: Event, cible: { logo: string }): void {
    const champ = evenement.target as HTMLInputElement;
    const fichier = champ.files?.[0];
    champ.value = '';
    if (!fichier) {
      return;
    }
    reduirePhoto(fichier, 160).then(
      (logo) => (cible.logo = logo),
      (e: Error) => this.erreurFormulaire.set(e.message)
    );
  }

  enregistrer(): void {
    const e = this.edition();
    if (!e) {
      return;
    }
    const appel = e.genre === 'service'
      ? this.serviceCatalogue.enregistrerService(e.id, { ...this.formService, nom: this.formService.nom.trim(), categorie: this.formService.categorie.trim() })
      : e.genre === 'reseau'
        ? this.serviceCatalogue.enregistrerReseau(e.id, { serviceId: e.service.id, ...this.formReseau, nom: this.formReseau.nom.trim() })
        : this.serviceCatalogue.enregistrerType(e.id, {
            serviceId: e.service.id, reseauId: e.reseau?.id ?? null, ...this.formType, libelle: this.formType.libelle.trim()
          });
    appel.subscribe({
      next: (s) => {
        this.edition.set(null);
        this.succes.set(`${s.nom} enregistré.`);
        this.charger();
      },
      error: (err) => this.erreurFormulaire.set(this.message(err, 'Enregistrement impossible.'))
    });
  }

  /** Reseau en attente de confirmation pour devenir un service a part. */
  readonly aDetacher = signal<{ service: ServiceFinancier; reseau: ReseauFinancier } | null>(null);

  detacher(s: ServiceFinancier, r: ReseauFinancier): void {
    this.erreurFormulaire.set(null);
    this.aDetacher.set({ service: s, reseau: r });
  }

  /** Dernier reseau actif : le service d'origine sera desactive. */
  dernierReseau(s: ServiceFinancier): boolean {
    return s.reseaux.filter((x) => x.actif).length === 1;
  }

  /**
   * Fait du reseau un service a part (Western Union, Ria... comme Xpress ou
   * Mixx) : son propre float, ses operations et baremes recopies.
   */
  confirmerDetachement(): void {
    const d = this.aDetacher();
    if (!d) {
      return;
    }
    this.serviceCatalogue.detacherReseau(d.reseau.id).subscribe({
      next: (nouveau) => {
        this.aDetacher.set(null);
        this.succes.set(`${nouveau.nom} est maintenant un service à part, avec son propre float.`);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(this.message(e, 'Opération impossible.'))
    });
  }

  sens(effet: number): string {
    return effet > 0 ? '+' : effet < 0 ? '−' : '=';
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
