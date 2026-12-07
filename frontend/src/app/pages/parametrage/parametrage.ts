import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Subscription, debounceTime, merge } from 'rxjs';
import { FormatDocuments, ModeleFacture, SocieteRequete } from '../../core/models/parametrage';
import { SocieteService } from '../../core/services/societe.service';
import { VALIDATION_FORMULAIRE } from '../../shared/validation-formulaire';
import { normaliserPays, optionsPays } from '../../shared/pays';
import { SelectRecherche } from '../../shared/select-recherche';
import { ouvrirFichier } from '../../shared/ouvrir-fichier';
import { SaisieNombre } from '../../shared/saisie-nombre';

/**
 * Parametrage de l'entreprise (chapitre 39).
 * <p>
 * Ce qui est saisi ici sert partout : entete des factures et des rapports,
 * nom de la barre laterale et logo de la page de connexion. C'est le seul
 * endroit ou ces informations se modifient.
 */
@Component({
  selector: 'app-parametrage',
  imports: [SaisieNombre, ReactiveFormsModule, VALIDATION_FORMULAIRE, SelectRecherche],
  templateUrl: './parametrage.html',
  styleUrl: './parametrage.scss'
})
export class Parametrage implements OnInit {
  constructor() {
    inject(DestroyRef).onDestroy(() => this.liberer());
  }

  private readonly fb = inject(FormBuilder);
  private readonly service = inject(SocieteService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly destroyRef = inject(DestroyRef);

  readonly logo = signal<string | null>(null);
  /** Liste des pays, plus l'ancienne saisie libre si elle n'y figure pas. */
  readonly optionsPays = signal(optionsPays());
  readonly chargement = signal(true);
  readonly enregistrement = signal(false);
  readonly televersement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  readonly formulaire = this.fb.nonNullable.group({
    nom: ['', [Validators.required]],
    sigle: [''],
    formeJuridique: [''],
    adresse: [''],
    ville: [''],
    pays: ['' as string | null],
    telephone: [''],
    email: [''],
    siteWeb: [''],
    nif: [''],
    rccm: [''],
    banque: [''],
    compteBancaire: [''],
    mentionsFacture: [''],
    tauxTva: [18, [Validators.required, Validators.min(0), Validators.max(100)]],
    formatDocuments: ['A4' as FormatDocuments],
    modeleFacture: ['CLASSIQUE' as ModeleFacture]
  });

  /** Modeles de facture proposes ; leurs couleurs viennent de la charte de Nova. */
  readonly modeles: { valeur: ModeleFacture; libelle: string; description: string }[] = [
    { valeur: 'CLASSIQUE', libelle: 'Classique', description: 'Bandeaux bleu et anthracite arrondis' },
    { valeur: 'MODERNE', libelle: 'Moderne', description: 'Bandeau anthracite, bleu du logo, lignes alternees' }
  ];

  // Apercu : facture d'exemple au modele et au format choisis, avant enregistrement.
  readonly apercuUrl = signal<SafeResourceUrl | null>(null);
  readonly apercuChargement = signal(false);
  readonly apercuErreur = signal<string | null>(null);
  private urlBrute: string | null = null;
  private chargementApercu?: Subscription;
  /** Modele et format enregistres, pour signaler un choix pas encore enregistre. */
  private readonly enregistre = signal<{ modele: ModeleFacture; format: FormatDocuments } | null>(null);
  private readonly valeurs = toSignal(this.formulaire.valueChanges, { initialValue: this.formulaire.getRawValue() });
  readonly choixModifie = computed(() => {
    const e = this.enregistre();
    const v = this.valeurs();
    return !!e && (e.modele !== v.modeleFacture || e.format !== v.formatDocuments);
  });
  readonly libelleModele = computed(() =>
    this.modeles.find((m) => m.valeur === this.valeurs().modeleFacture)?.libelle ?? '');

  /** Formats proposes pour les documents imprimes. */
  readonly formats: { valeur: FormatDocuments; description: string }[] = [
    { valeur: 'A4', description: 'Feuille entiere (21 x 29,7 cm)' },
    { valeur: 'A5', description: 'Demi-feuille (14,8 x 21 cm)' }
  ];

  ngOnInit(): void {
    this.service.lire().subscribe({
      next: (societe) => {
        this.optionsPays.set(optionsPays(normaliserPays(societe.pays)));
        this.formulaire.patchValue({
          nom: societe.nom ?? '',
          sigle: societe.sigle ?? '',
          formeJuridique: societe.formeJuridique ?? '',
          adresse: societe.adresse ?? '',
          ville: societe.ville ?? '',
          pays: normaliserPays(societe.pays),
          telephone: societe.telephone ?? '',
          email: societe.email ?? '',
          siteWeb: societe.siteWeb ?? '',
          nif: societe.nif ?? '',
          rccm: societe.rccm ?? '',
          banque: societe.banque ?? '',
          compteBancaire: societe.compteBancaire ?? '',
          mentionsFacture: societe.mentionsFacture ?? '',
          tauxTva: societe.tauxTva ?? 18,
          formatDocuments: societe.formatDocuments ?? 'A4',
          modeleFacture: societe.modeleFacture ?? 'CLASSIQUE'
        });
        this.enregistre.set({ modele: societe.modeleFacture ?? 'CLASSIQUE', format: societe.formatDocuments ?? 'A4' });
        this.logo.set(societe.logo ?? null);
        this.chargement.set(false);
        this.chargerApercu();
        merge(this.formulaire.controls.modeleFacture.valueChanges, this.formulaire.controls.formatDocuments.valueChanges)
          .pipe(debounceTime(250), takeUntilDestroyed(this.destroyRef))
          .subscribe(() => this.chargerApercu());
      },
      error: () => {
        this.chargement.set(false);
        this.erreur.set('Chargement du parametrage impossible.');
      }
    });
  }

  enregistrer(): void {
    if (this.formulaire.invalid || this.enregistrement()) {
      this.formulaire.markAllAsTouched();
      return;
    }
    this.messages();
    this.enregistrement.set(true);
    this.service.enregistrer(this.formulaire.getRawValue() as SocieteRequete).subscribe({
      next: (societe) => {
        this.enregistrement.set(false);
        this.enregistre.set({ modele: societe.modeleFacture ?? 'CLASSIQUE', format: societe.formatDocuments ?? 'A4' });
        this.succes.set('Parametrage enregistre. Il s\'applique aux prochains documents edites.');
      },
      error: (reponse) => {
        this.enregistrement.set(false);
        this.erreur.set(reponse.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  /** Recharge l'apercu au modele et au format choisis ; la requete precedente est abandonnee. */
  chargerApercu(): void {
    const { modeleFacture, formatDocuments } = this.formulaire.getRawValue();
    this.chargementApercu?.unsubscribe();
    this.apercuChargement.set(true);
    this.apercuErreur.set(null);
    this.chargementApercu = this.service.apercuFacture(modeleFacture, formatDocuments).subscribe({
      next: (pdf) => {
        this.liberer();
        this.urlBrute = URL.createObjectURL(pdf);
        // Sans barre d'outils : la page entiere tient dans le cadre.
        this.apercuUrl.set(this.sanitizer.bypassSecurityTrustResourceUrl(`${this.urlBrute}#toolbar=0&view=Fit`));
        this.apercuChargement.set(false);
      },
      error: () => {
        this.apercuChargement.set(false);
        this.apercuErreur.set('Apercu indisponible.');
      }
    });
  }

  /** L'apercu dans un nouvel onglet, a taille reelle. */
  ouvrirApercu(): void {
    const { modeleFacture, formatDocuments } = this.formulaire.getRawValue();
    ouvrirFichier(this.service.apercuFacture(modeleFacture, formatDocuments), 'apercu-facture.pdf');
  }

  private liberer(): void {
    if (this.urlBrute) {
      URL.revokeObjectURL(this.urlBrute);
      this.urlBrute = null;
    }
  }

  /** Le logo est envoye des sa selection : il n'y a rien d'autre a decider. */
  choisirLogo(evenement: Event): void {
    const entree = evenement.target as HTMLInputElement;
    const fichier = entree.files?.[0];
    if (!fichier) {
      return;
    }
    this.messages();
    this.televersement.set(true);
    this.service.televerserLogo(fichier).subscribe({
      next: (societe) => {
        this.televersement.set(false);
        this.logo.set(societe.logo ?? null);
        this.succes.set('Logo enregistre.');
        this.chargerApercu();
        entree.value = '';
      },
      error: (reponse) => {
        this.televersement.set(false);
        this.erreur.set(reponse.error?.message ?? 'Envoi du logo impossible.');
        entree.value = '';
      }
    });
  }

  retirerLogo(): void {
    this.messages();
    this.service.supprimerLogo().subscribe({
      next: () => {
        this.logo.set(null);
        this.succes.set('Logo retire.');
        this.chargerApercu();
      },
      error: () => this.erreur.set('Suppression du logo impossible.')
    });
  }

  private messages(): void {
    this.erreur.set(null);
    this.succes.set(null);
  }
}
