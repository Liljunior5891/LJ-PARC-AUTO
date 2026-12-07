import { Directive, ElementRef, HostListener, OnInit, forwardRef, inject } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';

/**
 * Champs numeriques avec separateur de milliers : « 1 250 000 » s'affiche pendant
 * la saisie, le formulaire recoit toujours un nombre (ou null si vide).
 *
 * Le champ devient un champ texte (clavier numerique sur telephone) : un champ
 * « number » du navigateur n'accepte pas les espaces. La virgule et le point
 * servent de separateur decimal ; le curseur reste a sa place pendant la frappe.
 * Fleche haut / bas : +/- le pas du champ (1 par defaut), comme avant.
 */
@Directive({
  selector: 'input[type=number][ngModel], input[type=number][formControlName], input[type=number][formControl]',
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => SaisieNombre), multi: true }],
  host: { '[attr.data-nombre]': '""' }
})
export class SaisieNombre implements ControlValueAccessor, OnInit {
  private readonly champ = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;
  private surChangement: (valeur: number | null) => void = () => undefined;
  private surContact: () => void = () => undefined;

  ngOnInit(): void {
    const decimal = this.champ.step === 'any' || (!!this.champ.step && !Number.isInteger(Number(this.champ.step)));
    this.champ.type = 'text';
    this.champ.inputMode = decimal || Number(this.champ.min) < 0 ? 'decimal' : 'numeric';
    this.champ.autocomplete = 'off';
  }

  writeValue(valeur: unknown): void {
    const nombre = valeur === null || valeur === undefined || valeur === '' ? null : Number(valeur);
    // Jamais de notation « 1e-7 » : le nombre est ecrit en entier avant d'etre groupe.
    this.champ.value = nombre === null || Number.isNaN(nombre) ? ''
      : formaterNombre(nombre.toLocaleString('en-US', { useGrouping: false, maximumFractionDigits: 20 }));
  }

  registerOnChange(fn: (valeur: number | null) => void): void {
    this.surChangement = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.surContact = fn;
  }

  setDisabledState(desactive: boolean): void {
    this.champ.disabled = desactive;
  }

  @HostListener('input')
  saisir(): void {
    const brut = this.champ.value;
    const curseur = this.champ.selectionStart ?? brut.length;
    // Position exprimee en caracteres utiles (chiffres, signe, virgule) avant le curseur.
    const utilesAvant = brut.slice(0, curseur).replace(/[^0-9,.\-]/g, '').length;
    const affiche = formaterNombre(brut);
    this.champ.value = affiche;
    let position = 0;
    for (let vus = 0; position < affiche.length && vus < utilesAvant; position++) {
      if (/[0-9,\-]/.test(affiche[position])) {
        vus++;
      }
    }
    this.champ.setSelectionRange(position, position);
    this.surChangement(lireNombre(affiche));
  }

  @HostListener('blur')
  quitter(): void {
    // « 12, » devient « 12 » en sortant du champ.
    this.champ.value = this.champ.value.replace(/,$/, '');
    this.surContact();
  }

  @HostListener('keydown', ['$event'])
  fleches(e: KeyboardEvent): void {
    if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') {
      return;
    }
    e.preventDefault();
    const pas = Number(this.champ.step) > 0 ? Number(this.champ.step) : 1;
    let valeur = (lireNombre(this.champ.value) ?? 0) + (e.key === 'ArrowUp' ? pas : -pas);
    if (this.champ.min !== '' && valeur < Number(this.champ.min)) {
      valeur = Number(this.champ.min);
    }
    if (this.champ.max !== '' && valeur > Number(this.champ.max)) {
      valeur = Number(this.champ.max);
    }
    valeur = Math.round(valeur * 1e6) / 1e6;
    this.writeValue(valeur);
    this.surChangement(valeur);
  }
}

/** « 1250000,5 » ou « 1 250 000.5 » -> « 1 250 000,5 » ; garde une virgule finale en cours de frappe. */
export function formaterNombre(texte: string): string {
  let t = texte.replace(/[\s  ]/g, '').replace(/\./g, ',').replace(/[^0-9,\-]/g, '');
  const negatif = t.startsWith('-');
  t = t.replace(/-/g, '');
  const [entier, ...reste] = t.split(',');
  const groupe = entier.replace(/^0+(?=\d)/, '').replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  const decimales = reste.length ? ',' + reste.join('') : '';
  return (negatif ? '-' : '') + groupe + decimales;
}

/** Nombre contenu dans le texte affiche ; null si vide ou incomplet (« - », « , »). */
export function lireNombre(texte: string): number | null {
  const t = texte.replace(/[\s  ]/g, '').replace(',', '.');
  if (t === '' || t === '-' || t === '.' || t === '-.') {
    return null;
  }
  const n = Number(t);
  return Number.isNaN(n) ? null : n;
}
