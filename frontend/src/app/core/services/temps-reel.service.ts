import { Injectable, inject, signal } from '@angular/core';
import { environment } from '../../../environments/environment';
import { AuthService } from '../auth/auth.service';

type Rappel = (corps: string) => void;

/** Battement envoye au serveur : garde la connexion ouverte a travers le proxy (delai de 120 s). */
const BATTEMENT_MS = 30_000;
const ATTENTE_MIN_MS = 2_000;
const ATTENTE_MAX_MS = 60_000;

/**
 * Canaux temps reel de l'entreprise (positions et alertes GPS), en STOMP sur une
 * WebSocket native : pas de bibliotheque, le protocole se limite ici a CONNECT,
 * SUBSCRIBE et MESSAGE. Le jeton de session part dans la trame CONNECT, le
 * navigateur ne pouvant pas poser d'en-tete a l'ouverture de la WebSocket.
 * Une seule connexion pour tous les abonnes ; elle se rouvre seule apres une coupure.
 */
@Injectable({ providedIn: 'root' })
export class TempsReelService {
  private readonly auth = inject(AuthService);

  /** Vrai quand la connexion est ouverte et acceptee par le serveur. */
  readonly connecte = signal(false);

  private socket?: WebSocket;
  private tampon = '';
  private compteur = 0;
  private attente = ATTENTE_MIN_MS;
  private battement?: ReturnType<typeof setInterval>;
  private relance?: ReturnType<typeof setTimeout>;
  private readonly abonnements = new Map<string, { destination: string; rappel: Rappel }>();

  /** Canal de l'entreprise de l'utilisateur, ou null (super-administrateur, assistance). */
  canal(suffixe: string): string | null {
    const u = this.auth.utilisateur();
    return u?.entrepriseId && !u.assistance ? `/topic/entreprises/${u.entrepriseId}${suffixe}` : null;
  }

  /** S'abonne a une destination ; renvoie la fonction de desabonnement. */
  abonner(destination: string, rappel: Rappel): () => void {
    const id = `abo-${++this.compteur}`;
    this.abonnements.set(id, { destination, rappel });
    if (this.connecte()) {
      this.envoyer(`SUBSCRIBE\nid:${id}\ndestination:${destination}\n\n`);
    } else {
      this.ouvrir();
    }
    return () => {
      this.abonnements.delete(id);
      if (this.connecte()) {
        this.envoyer(`UNSUBSCRIBE\nid:${id}\n\n`);
      }
      if (this.abonnements.size === 0) {
        this.fermer();
      }
    };
  }

  private adresse(): string {
    const base = environment.apiUrl.replace(/\/api$/, '');
    const http = base.startsWith('http') ? base : window.location.origin + base;
    return http.replace(/^http/, 'ws') + '/ws/websocket';
  }

  private ouvrir(): void {
    if (this.socket || this.relance) {
      return;
    }
    const jeton = this.auth.token;
    if (!jeton) {
      return;
    }
    const socket = new WebSocket(this.adresse());
    this.socket = socket;
    this.tampon = '';
    socket.onopen = () =>
      this.envoyer(`CONNECT\naccept-version:1.2\nheart-beat:0,0\nAuthorization:Bearer ${jeton}\n\n`);
    socket.onmessage = (e) => this.recevoir(typeof e.data === 'string' ? e.data : '');
    socket.onclose = () => this.apresCoupure(socket);
    socket.onerror = () => socket.close();
  }

  private recevoir(donnees: string): void {
    this.tampon += donnees;
    let fin: number;
    while ((fin = this.tampon.indexOf('\0')) >= 0) {
      const trame = this.tampon.slice(0, fin).replace(/^[\r\n]+/, '');
      this.tampon = this.tampon.slice(fin + 1);
      this.traiter(trame);
    }
    // Battements du serveur (lignes vides) : rien a garder.
    if (/^[\r\n]*$/.test(this.tampon)) {
      this.tampon = '';
    }
  }

  private traiter(trame: string): void {
    const separation = trame.indexOf('\n\n');
    const entete = separation >= 0 ? trame.slice(0, separation) : trame;
    const corps = separation >= 0 ? trame.slice(separation + 2) : '';
    const [commande, ...lignes] = entete.split('\n').map((l) => l.replace(/\r$/, ''));
    const valeur = (nom: string) => lignes.find((l) => l.startsWith(nom + ':'))?.slice(nom.length + 1);

    if (commande === 'CONNECTED') {
      this.connecte.set(true);
      this.attente = ATTENTE_MIN_MS;
      this.abonnements.forEach((a, id) => this.envoyer(`SUBSCRIBE\nid:${id}\ndestination:${a.destination}\n\n`));
      this.battement = setInterval(() => this.socket?.readyState === WebSocket.OPEN && this.socket.send('\n'),
        BATTEMENT_MS);
    } else if (commande === 'MESSAGE') {
      const abonnement = this.abonnements.get(valeur('subscription') ?? '');
      abonnement?.rappel(corps);
    } else if (commande === 'ERROR') {
      // Connexion ou abonnement refuse : on espace les nouvelles tentatives.
      this.attente = ATTENTE_MAX_MS;
      this.socket?.close();
    }
  }

  private apresCoupure(socket: WebSocket): void {
    if (this.socket !== socket) {
      return;
    }
    this.socket = undefined;
    this.connecte.set(false);
    clearInterval(this.battement);
    if (this.abonnements.size > 0) {
      this.relance = setTimeout(() => {
        this.relance = undefined;
        this.ouvrir();
      }, this.attente);
      this.attente = Math.min(this.attente * 2, ATTENTE_MAX_MS);
    }
  }

  private fermer(): void {
    clearTimeout(this.relance);
    this.relance = undefined;
    const socket = this.socket;
    this.socket = undefined;
    this.connecte.set(false);
    clearInterval(this.battement);
    if (socket && socket.readyState === WebSocket.OPEN) {
      this.envoyer('DISCONNECT\n\n', socket);
    }
    socket?.close();
  }

  private envoyer(trame: string, socket = this.socket): void {
    if (socket?.readyState === WebSocket.OPEN) {
      socket.send(trame + '\0');
    }
  }
}
