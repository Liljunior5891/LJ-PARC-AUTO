import {
  DestroyRef,
  Directive,
  DoCheck,
  ElementRef,
  Renderer2,
  forwardRef,
  inject,
  output
} from '@angular/core';
import {
  AbstractControl,
  FormGroup,
  FormGroupDirective,
  NG_VALIDATORS,
  NgControl,
  NgForm,
  ValidationErrors,
  Validator,
  Validators
} from '@angular/forms';

/** Libelle d'un champ, sans l'asterisque ni les boutons places dans l'etiquette. */
function libelleDuChamp(element: Element): string | null {
  const etiquette = element.closest('.champ')?.querySelector('label');
  if (!etiquette) {
    return null;
  }
  const copie = etiquette.cloneNode(true) as HTMLElement;
  copie.querySelectorAll('button, .requis').forEach((e) => e.remove());
  return copie.textContent?.replace(/\*/g, '').replace(/\s+/g, ' ').trim() || null;
}

/**
 * Marque d'un asterisque rouge l'etiquette d'un champ obligatoire.
 * <p>
 * Un champ est obligatoire quand son controle porte {@link Validators.required}
 * (formulaire reactif) ou l'attribut `required` (formulaire ngModel, y compris
 * `[required]="condition"` : la marque suit la condition). Une etiquette qui
 * porte deja son asterisque, ecrit a la main, n'est pas modifiee.
 */
@Directive({ selector: '[formControlName],[ngModel][required]' })
export class ChampObligatoire implements DoCheck {
  private readonly controle = inject(NgControl, { self: true });
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly renderer = inject(Renderer2);
  private marque?: HTMLElement;

  ngDoCheck(): void {
    const element = this.element.nativeElement;
    const obligatoire = !!this.controle.control?.hasValidator(Validators.required)
      || (element.hasAttribute('required') && element.getAttribute('required') !== 'false');
    if (obligatoire === !!this.marque) {
      return;
    }
    if (!obligatoire) {
      this.marque?.remove();
      this.marque = undefined;
      return;
    }
    const etiquette = element.closest('.champ')?.querySelector('label');
    if (!etiquette || etiquette.querySelector('.requis') || etiquette.textContent?.includes('*')) {
      return;
    }
    this.marque = this.renderer.createElement('span');
    this.renderer.addClass(this.marque, 'requis');
    this.renderer.setAttribute(this.marque, 'aria-hidden', 'true');
    this.renderer.appendChild(this.marque, this.renderer.createText(' *'));
    this.renderer.appendChild(etiquette, this.marque);
  }
}

/**
 * Un texte obligatoire fait seulement d'espaces compte comme vide (l'attribut
 * `required` d'Angular l'accepterait).
 */
@Directive({
  selector: 'input[ngModel][required]:not([type=checkbox]):not([type=radio]),textarea[ngModel][required]',
  providers: [{ provide: NG_VALIDATORS, useExisting: forwardRef(() => TexteObligatoire), multi: true }]
})
export class TexteObligatoire implements Validator {
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);

  validate(controle: AbstractControl): ValidationErrors | null {
    const element = this.element.nativeElement;
    const obligatoire = element.hasAttribute('required') && element.getAttribute('required') !== 'false';
    return obligatoire && typeof controle.value === 'string' && controle.value.trim() === ''
      ? { required: true }
      : null;
  }
}

/**
 * Message des champs a remplir ou a corriger, commun aux formulaires reactifs
 * et aux formulaires ngModel.
 * <p>
 * A la soumission d'un formulaire invalide, chaque champ fautif passe en
 * rouge, un message liste ceux a remplir ou a corriger, a cote du bouton
 * d'enregistrement, et le curseur va au premier. Le message disparait des que
 * le formulaire devient valide.
 */
class AlerteChamps {
  private message?: HTMLElement;

  constructor(
    private readonly groupe: () => FormGroup,
    private readonly form: HTMLFormElement,
    private readonly renderer: Renderer2
  ) {}

  /** Vrai si le formulaire peut partir ; sinon signale les champs fautifs. */
  verifier(): boolean {
    const groupe = this.groupe();
    if (groupe.valid) {
      this.retirer();
      return true;
    }
    groupe.markAllAsTouched();
    this.afficher();
    // Le premier champ fautif recoit le focus (pour une liste Select2, son selecteur visible).
    const premier = this.form.querySelector<HTMLElement>(
      'input.ng-invalid, select.ng-invalid, textarea.ng-invalid, app-select-recherche.ng-invalid select'
    );
    const cible = premier?.closest('.champ')?.querySelector<HTMLElement>('.select2-selection') ?? premier;
    cible?.focus();
    cible?.scrollIntoView({ block: 'center', behavior: 'smooth' });
    return false;
  }

  /** A chaque changement d'etat : le message suit la saisie une fois affiche. */
  suivre(): void {
    if (this.groupe().valid) {
      this.retirer();
    } else if (this.message) {
      this.afficher();
    }
  }

  /** Message place juste avant les boutons : la ou l'utilisateur vient de cliquer. */
  private afficher(): void {
    const { aRemplir, aCorriger } = this.champsFautifs();
    if (!aRemplir.length && !aCorriger.length) {
      this.retirer();
      return;
    }
    if (!this.message) {
      this.message = this.renderer.createElement('div') as HTMLElement;
      this.renderer.addClass(this.message, 'message');
      this.renderer.addClass(this.message, 'erreur');
      this.renderer.addClass(this.message, 'alerte-champs');
      this.renderer.setAttribute(this.message, 'role', 'alert');
      // Avant la barre de boutons du formulaire ; a defaut, juste avant le bouton d'envoi.
      const actions = Array.from(this.form.children).reverse()
        .find((e) => (e as HTMLElement).classList.contains('actions-formulaire'));
      const envoi = actions ? null : this.form.querySelector('button[type=submit]');
      if (envoi?.parentElement) {
        this.renderer.insertBefore(envoi.parentElement, this.message, envoi);
      } else {
        this.renderer.insertBefore(this.form, this.message, actions ?? null);
      }
    }
    const phrases: string[] = [];
    if (aRemplir.length) {
      phrases.push(`Champs obligatoires à remplir : ${aRemplir.join(', ')}.`);
    }
    if (aCorriger.length) {
      phrases.push(`Valeurs à corriger : ${aCorriger.join(', ')}.`);
    }
    this.message.textContent = phrases.join(' ');
  }

  retirer(): void {
    this.message?.remove();
    this.message = undefined;
  }

  /** Libelles des champs invalides, separes entre vides et mal remplis. */
  private champsFautifs(): { aRemplir: string[]; aCorriger: string[] } {
    const aRemplir: string[] = [];
    const aCorriger: string[] = [];
    // Dans l'ordre de l'ecran, et non dans celui ou les champs se sont declares.
    const fautifs = Object.entries(this.groupe().controls)
      .filter(([, controle]) => !controle.valid && !controle.disabled)
      .map(([nom, controle]) => ({
        nom,
        controle,
        element: this.form.querySelector(`[formcontrolname="${nom}"], [name="${nom}"]`)
      }))
      .sort((a, b) => !a.element || !b.element ? 0
        : a.element.compareDocumentPosition(b.element) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1);
    fautifs.forEach(({ nom, controle, element }) => {
      const libelle = (element && libelleDuChamp(element)) ?? nom;
      (controle.hasError('required') ? aRemplir : aCorriger).push(libelle);
    });
    return { aRemplir: [...new Set(aRemplir)], aCorriger: [...new Set(aCorriger)] };
  }
}

/**
 * Formulaire reactif : bloque l'enregistrement d'un formulaire incomplet et dit
 * pourquoi (voir {@link AlerteChamps}). Les ecrans gardent leur propre garde :
 * la requete n'est de toute facon pas envoyee.
 */
@Directive({
  selector: 'form[formGroup]',
  host: { '(submit)': 'verifier()' }
})
export class ValidationFormulaire {
  private readonly groupe = inject(FormGroupDirective, { self: true });
  private readonly alerte = new AlerteChamps(
    () => this.groupe.control, inject<ElementRef<HTMLFormElement>>(ElementRef).nativeElement, inject(Renderer2));

  constructor() {
    const abonnement = this.groupe.statusChanges?.subscribe(() => this.alerte.suivre());
    inject(DestroyRef).onDestroy(() => abonnement?.unsubscribe());
  }

  verifier(): void {
    this.alerte.verifier();
  }
}

/**
 * Formulaire ngModel : `<form appValider (valider)="enregistrer()">` a la place
 * de `(ngSubmit)`. Les champs obligatoires portent `required` (ou
 * `[required]="condition"`), les montants leurs bornes `min` / `max`.
 * Le bouton d'enregistrement reste actif : un clic sur un formulaire incomplet
 * signale les champs fautifs au lieu d'enregistrer, et `valider` n'est emis
 * que pour un formulaire complet.
 */
@Directive({
  selector: 'form[appValider]',
  host: { '(submit)': 'verifier()' }
})
export class ValiderFormulaire {
  readonly valider = output<void>();
  private readonly ngForm = inject(NgForm, { self: true });
  private readonly alerte = new AlerteChamps(
    () => this.ngForm.form, inject<ElementRef<HTMLFormElement>>(ElementRef).nativeElement, inject(Renderer2));

  constructor() {
    const abonnement = this.ngForm.form.statusChanges.subscribe(() => this.alerte.suivre());
    inject(DestroyRef).onDestroy(() => abonnement.unsubscribe());
  }

  verifier(): void {
    if (this.alerte.verifier()) {
      this.valider.emit();
    }
  }
}

/**
 * Pour les formulaires sans validateurs (saisie libre et bouton d'action) :
 * message listant les champs obligatoires restes vides, ou null s'il n'en manque pas.
 */
export function messageChampsManquants(champs: Record<string, unknown>): string | null {
  const vides = Object.entries(champs)
    .filter(([, valeur]) => valeur === null || valeur === undefined
      || (typeof valeur === 'string' && valeur.trim() === '')
      || (typeof valeur === 'number' && Number.isNaN(valeur)))
    .map(([libelle]) => libelle);
  return vides.length ? `Champs obligatoires à remplir : ${vides.join(', ')}.` : null;
}

/** A importer dans tout composant qui porte un formulaire (reactif ou ngModel). */
export const VALIDATION_FORMULAIRE = [ChampObligatoire, TexteObligatoire, ValidationFormulaire, ValiderFormulaire] as const;
