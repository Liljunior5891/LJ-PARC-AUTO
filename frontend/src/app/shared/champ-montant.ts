import { Directive, ElementRef, forwardRef, inject, input } from '@angular/core';
import { AbstractControl, ControlValueAccessor, NG_VALIDATORS, NG_VALUE_ACCESSOR, ValidationErrors, Validator } from '@angular/forms';

/** Espace fine insécable : séparateur des milliers à la française. */
const SEPARATEUR = ' ';

/** 1500000 → « 1 500 000 » ; vide pour une valeur absente. */
export function formaterMontant(valeur: number | null | undefined): string {
  if (valeur == null || !Number.isFinite(valeur)) {
    return '';
  }
  const signe = valeur < 0 ? '-' : '';
  return signe + Math.abs(Math.trunc(valeur)).toString().replace(/\B(?=(\d{3})+(?!\d))/g, SEPARATEUR);
}

/**
 * Montant lu dans la saisie : les espaces, points et « F » sont ignorés
 * (« 1.500.000 F » → 1500000) ; des centimes éventuels (« 1500,50 ») sont
 * écartés, le franc CFA n'en ayant pas. Null si aucun chiffre.
 */
export function lireMontant(texte: string, negatifAutorise = false): number | null {
  const sansCentimes = texte.replace(/[.,]\d{1,2}\s*[A-Za-z]*\s*$/, '');
  const chiffres = sansCentimes.replace(/\D/g, '').slice(0, 15);
  if (!chiffres) {
    return null;
  }
  const n = Number(chiffres);
  return negatifAutorise && texte.trim().startsWith('-') ? -n : n;
}

/**
 * Champ de montant en francs CFA : les milliers se séparent pendant la frappe
 * (« 1 500 000 »), ce qui évite l'erreur d'un zéro en trop ou en moins. La
 * valeur du modèle reste un nombre entier (null si le champ est vide).
 *
 * S'utilise à la place d'un champ numérique :
 * `<input appMontant name="montant" min="1" [(ngModel)]="montant" />`.
 * `min` et `max` sont vérifiés comme pour un champ numérique ; sans `min`
 * (ou avec un `min` négatif), le signe moins est accepté.
 */
@Directive({
  selector: 'input[appMontant]',
  host: {
    type: 'text',
    inputmode: 'numeric',
    autocomplete: 'off',
    '(input)': 'saisir()',
    '(blur)': 'toucher()'
  },
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => ChampMontant), multi: true },
    { provide: NG_VALIDATORS, useExisting: forwardRef(() => ChampMontant), multi: true }
  ]
})
export class ChampMontant implements ControlValueAccessor, Validator {
  readonly min = input<number | string | null | undefined>(null);
  readonly max = input<number | string | null | undefined>(null);

  private readonly champ = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;
  private changer: (valeur: number | null) => void = () => undefined;
  private toucherModele: () => void = () => undefined;

  writeValue(valeur: number | string | null | undefined): void {
    const nombre = valeur == null || valeur === '' ? null : Number(valeur);
    this.champ.value = formaterMontant(nombre);
  }

  registerOnChange(fn: (valeur: number | null) => void): void {
    this.changer = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.toucherModele = fn;
  }

  setDisabledState(desactive: boolean): void {
    this.champ.disabled = desactive;
  }

  validate(controle: AbstractControl): ValidationErrors | null {
    const valeur = controle.value as number | null;
    if (valeur == null) {
      return null;
    }
    const min = this.borne(this.min());
    const max = this.borne(this.max());
    if (min != null && valeur < min) {
      return { min: { min, actual: valeur } };
    }
    if (max != null && valeur > max) {
      return { max: { max, actual: valeur } };
    }
    return null;
  }

  /** Reformate pendant la frappe en gardant le curseur derrière le même chiffre. */
  saisir(): void {
    const brut = this.champ.value;
    const curseur = this.champ.selectionStart ?? brut.length;
    const chiffresAvant = brut.slice(0, curseur).replace(/\D/g, '').length;
    const negatif = this.negatifAutorise() && brut.trim().startsWith('-');
    const valeur = lireMontant(brut, this.negatifAutorise());
    const texte = valeur == null ? (negatif ? '-' : '') : formaterMontant(valeur);
    this.champ.value = texte;

    let position = texte.startsWith('-') ? 1 : 0;
    for (let vus = 0; position < texte.length && vus < chiffresAvant; position++) {
      if (/\d/.test(texte[position])) {
        vus++;
      }
    }
    if (document.activeElement === this.champ) {
      this.champ.setSelectionRange(position, position);
    }
    this.changer(valeur);
  }

  toucher(): void {
    this.toucherModele();
  }

  private negatifAutorise(): boolean {
    const min = this.borne(this.min());
    return min == null || min < 0;
  }

  private borne(valeur: number | string | null | undefined): number | null {
    if (valeur == null || valeur === '') {
      return null;
    }
    const n = Number(valeur);
    return Number.isFinite(n) ? n : null;
  }
}
