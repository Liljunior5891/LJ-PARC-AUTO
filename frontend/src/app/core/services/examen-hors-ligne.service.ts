import { HttpBackend, HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Passation, QuestionEleve, ReactionSortie, TypeExamen } from '../models/examen';

/** Ce que le serveur envoie a la preparation : le sujet reste chiffre jusqu'au code de depart. */
export interface PaquetHorsLigne {
  examenId: number;
  titre: string;
  debut: string;
  fin: string;
  dureeMinutes: number;
  sel: string;
  iterations: number;
  sujet: string;
  medias: number[];
  prepareeLe: string;
  maintenant: string;
  /** Code d'acces de l'examen a saisir avec le code de depart. */
  codeRequis?: boolean;
  /** Ajoutes sur l'appareil. */
  eleveId?: number;
  decalage?: number;
  telechargeLe?: string;
}

/** Sujet dechiffre avec le code de depart. */
export interface SujetHorsLigne {
  examenId: number;
  titre: string;
  matiere: string;
  consignes?: string | null;
  type: TypeExamen;
  debut: string;
  finFenetre: string;
  dureeMinutes: number;
  sortiesTolerees: number;
  reactionSortie: ReactionSortie;
  retourArriere: boolean;
  pleinEcran: boolean;
  bloquerCopier: boolean;
  filigrane: boolean;
  camera: boolean;
  cameraIntervalleSecondes: number;
  eleve: string;
  matricule: string;
  secret: string;
  questions: QuestionEleve[];
  prolongations: { minutes: number; empreinte: string }[];
  /** Empreinte du code d'acces de l'examen, s'il en a un. */
  codeAccesEmpreinte?: string;
}

/** Photo ou fichier pris sans reseau, envoye au retour d'internet. */
export interface EnvoiEnAttente {
  id?: number;
  examenId: number;
  type: 'PHOTO' | 'FICHIER';
  questionId?: number;
  nom?: string;
  contenu: Blob;
  le: string;
}

const BASE = 'nova-examen-hors-ligne';
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

/** Code saisi remis en forme comme le fait le serveur (sans tirets ni espaces, en majuscules). */
export function normaliserCode(saisi: string): string {
  return (saisi ?? '').toUpperCase().replace(/[^A-Z0-9]/g, '');
}

function deBase64(b64: string): Uint8Array<ArrayBuffer> {
  const binaire = atob(b64);
  const octets = new Uint8Array(binaire.length);
  for (let i = 0; i < binaire.length; i++) {
    octets[i] = binaire.charCodeAt(i);
  }
  return octets;
}

function enBase64(octets: ArrayBuffer | Uint8Array): string {
  const t = octets instanceof Uint8Array ? octets : new Uint8Array(octets);
  let binaire = '';
  t.forEach((o) => (binaire += String.fromCharCode(o)));
  return btoa(binaire);
}

function enBase64Url(octets: ArrayBuffer): string {
  return enBase64(octets).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/**
 * Examens sans internet, cote eleve : sujets telecharges a l'avance (IndexedDB), ouverture
 * par le code de depart (PBKDF2 + AES-GCM, comme le serveur), codes de prolongation reconnus
 * sur l'appareil, signatures de la copie et du recu, photos et fichiers en attente d'envoi.
 */
@Injectable({ providedIn: 'root' })
export class ExamenHorsLigneService {
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly api = `${environment.apiUrl}/public/examen`;
  private base?: Promise<IDBDatabase>;

  private entetes(jeton: string): { headers: HttpHeaders } {
    return { headers: new HttpHeaders({ 'X-Jeton-Eleve': jeton }) };
  }

  // ------------------------------------------------------------ telechargement

  /** Telecharge (ou rafraichit) le sujet chiffre et ses medias manquants. */
  async preparer(examenId: number, eleveId: number, jeton: string): Promise<PaquetHorsLigne> {
    const p = await firstValueFrom(this.http.post<PaquetHorsLigne>(`${this.api}/eleve/examens/${examenId}/preparation`, {},
      this.entetes(jeton)));
    p.eleveId = eleveId;
    p.decalage = new Date(p.maintenant).getTime() - Date.now();
    p.telechargeLe = new Date().toISOString();
    // Sujet refait sur le serveur (telechargements annules puis questions modifiees) : medias a recharger.
    const ancien = await this.paquet(examenId);
    if (ancien && ancien.prepareeLe !== p.prepareeLe) {
      for (const q of ancien.medias) {
        await this.supprimer('medias', `${examenId}:${q}`);
      }
    }
    for (const q of p.medias) {
      const cle = `${examenId}:${q}`;
      if (!(await this.lire<ArrayBuffer>('medias', cle))) {
        try {
          const octets = await firstValueFrom(this.http.get(`${this.api}/eleve/examens/${examenId}/preparation/medias/${q}`,
            { ...this.entetes(jeton), responseType: 'arraybuffer' }));
          await this.ecrire('medias', octets, cle);
        } catch {
          // Media trop lourd ou indisponible : il se chargera en ligne.
        }
      }
    }
    await this.ecrire('paquets', p);
    return p;
  }

  paquet(examenId: number): Promise<PaquetHorsLigne | undefined> {
    return this.lire<PaquetHorsLigne>('paquets', examenId);
  }

  /** Sujets telecharges par cet eleve sur cet appareil. */
  async paquets(eleveId: number): Promise<PaquetHorsLigne[]> {
    return (await this.tous<PaquetHorsLigne>('paquets')).filter((p) => p.eleveId === eleveId);
  }

  async oublier(examenId: number): Promise<void> {
    const p = await this.paquet(examenId);
    for (const q of p?.medias ?? []) {
      await this.supprimer('medias', `${examenId}:${q}`);
    }
    await this.supprimer('paquets', examenId);
  }

  // ------------------------------------------------------------ ouverture par le code de depart

  /** Cle brute (base64) derivee du code ; nulle si le code n'ouvre pas le sujet. */
  async ouvrir(p: PaquetHorsLigne, code: string): Promise<{ sujet: SujetHorsLigne; cle: string } | null> {
    const brute = await this.deriver(code, p.sel, p.iterations);
    try {
      const clair = await this.dechiffrer(brute, deBase64(p.sujet));
      return { sujet: JSON.parse(new TextDecoder().decode(clair)), cle: enBase64(brute) };
    } catch {
      return null;
    }
  }

  /** Media d'une question, dechiffre depuis l'appareil ; nul s'il n'a pas ete telecharge. */
  async media(examenId: number, questionId: number, cle: string, nature?: string | null): Promise<Blob | null> {
    const chiffre = await this.lire<ArrayBuffer>('medias', `${examenId}:${questionId}`);
    if (!chiffre) {
      return null;
    }
    try {
      const clair = await this.dechiffrer(deBase64(cle), new Uint8Array(chiffre));
      return new Blob([clair], nature === 'PDF' ? { type: 'application/pdf' } : {});
    } catch {
      return null;
    }
  }

  /** Minutes rendues par un code de prolongation, reconnu par son empreinte ; nul si le code est faux. */
  async prolongation(sel: string, iterations: number, empreintes: { minutes: number; empreinte: string }[],
                     code: string): Promise<number | null> {
    if (normaliserCode(code).length !== 10) {
      return null;
    }
    const empreinte = enBase64(await this.deriver(code, sel, iterations));
    return empreintes.find((x) => x.empreinte === empreinte)?.minutes ?? null;
  }

  /** Signature HMAC-SHA256 (base64url), la meme que celle verifiee par le serveur. */
  async signer(secret: string, message: string): Promise<string> {
    const cle = await crypto.subtle.importKey('raw', deBase64(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
    return enBase64Url(await crypto.subtle.sign('HMAC', cle, new TextEncoder().encode(message)));
  }

  /** Recu de remise lisible (8 caracteres) : l'eleve le note, il figure au journal de sa copie. */
  async recu(secret: string, message: string): Promise<string> {
    const cle = await crypto.subtle.importKey('raw', deBase64(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
    const octets = new Uint8Array(await crypto.subtle.sign('HMAC', cle, new TextEncoder().encode(message)));
    return Array.from(octets.slice(0, 8), (o) => ALPHABET[o % ALPHABET.length]).join('');
  }

  /** Passation construite sur l'appareil a partir du sujet ; numero de copie negatif tant que le serveur ne la connait pas. */
  passation(sujet: SujetHorsLigne, commenceeLe: Date): Passation {
    const fin = Math.min(commenceeLe.getTime() + sujet.dureeMinutes * 60000, new Date(sujet.finFenetre).getTime());
    return {
      copieId: -sujet.examenId, examenId: sujet.examenId, titre: sujet.titre, matiere: sujet.matiere, consignes: sujet.consignes,
      type: sujet.type, statut: 'EN_COURS', commenceeLe: commenceeLe.toISOString(), finPrevue: new Date(fin).toISOString(),
      maintenant: commenceeLe.toISOString(), sorties: 0, sortiesTolerees: sujet.sortiesTolerees,
      reactionSortie: sujet.reactionSortie, retourArriere: sujet.retourArriere, pleinEcran: sujet.pleinEcran,
      bloquerCopier: sujet.bloquerCopier, filigrane: sujet.filigrane, camera: sujet.camera,
      cameraIntervalleSecondes: sujet.cameraIntervalleSecondes, eleve: sujet.eleve, matricule: sujet.matricule,
      questions: sujet.questions, reponses: [], codesProlongation: true
    };
  }

  // ------------------------------------------------------------ envois en attente

  ajouterAttente(e: EnvoiEnAttente): Promise<unknown> {
    return this.ecrire('attente', e);
  }

  async attentes(examenId: number): Promise<EnvoiEnAttente[]> {
    return (await this.tous<EnvoiEnAttente>('attente')).filter((e) => e.examenId === examenId);
  }

  retirerAttente(id: number): Promise<void> {
    return this.supprimer('attente', id);
  }

  // ------------------------------------------------------------ chiffrement

  private async deriver(code: string, sel: string, iterations: number): Promise<Uint8Array<ArrayBuffer>> {
    const base = await crypto.subtle.importKey('raw', new TextEncoder().encode(normaliserCode(code)), 'PBKDF2', false, ['deriveBits']);
    return new Uint8Array(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: deBase64(sel), iterations }, base, 256));
  }

  private async dechiffrer(brute: Uint8Array<ArrayBuffer>, donnees: Uint8Array<ArrayBuffer>): Promise<ArrayBuffer> {
    const cle = await crypto.subtle.importKey('raw', brute, 'AES-GCM', false, ['decrypt']);
    return crypto.subtle.decrypt({ name: 'AES-GCM', iv: donnees.slice(0, 12) }, cle, donnees.slice(12));
  }

  // ------------------------------------------------------------ IndexedDB

  private ouvrirBase(): Promise<IDBDatabase> {
    this.base ??= new Promise((resolve, reject) => {
      const r = indexedDB.open(BASE, 1);
      r.onupgradeneeded = () => {
        const db = r.result;
        db.createObjectStore('paquets', { keyPath: 'examenId' });
        db.createObjectStore('medias');
        db.createObjectStore('attente', { keyPath: 'id', autoIncrement: true });
      };
      r.onsuccess = () => resolve(r.result);
      r.onerror = () => reject(r.error);
    });
    return this.base;
  }

  private async requete<T>(magasin: string, mode: IDBTransactionMode, action: (s: IDBObjectStore) => IDBRequest): Promise<T> {
    const db = await this.ouvrirBase();
    return new Promise<T>((resolve, reject) => {
      const r = action(db.transaction(magasin, mode).objectStore(magasin));
      r.onsuccess = () => resolve(r.result as T);
      r.onerror = () => reject(r.error);
    });
  }

  private lire<T>(magasin: string, cle: IDBValidKey): Promise<T | undefined> {
    return this.requete<T | undefined>(magasin, 'readonly', (s) => s.get(cle));
  }

  private tous<T>(magasin: string): Promise<T[]> {
    return this.requete<T[]>(magasin, 'readonly', (s) => s.getAll());
  }

  private ecrire(magasin: string, valeur: unknown, cle?: IDBValidKey): Promise<unknown> {
    return this.requete(magasin, 'readwrite', (s) => (cle === undefined ? s.put(valeur) : s.put(valeur, cle)));
  }

  private supprimer(magasin: string, cle: IDBValidKey): Promise<void> {
    return this.requete(magasin, 'readwrite', (s) => s.delete(cle));
  }
}
