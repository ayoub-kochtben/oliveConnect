import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { catchError, of, switchMap } from 'rxjs';

import { erreursParChamp, texteErreur } from '../../../core/erreurs/message-erreur';
import { PanneauLateral } from '../../../shared/ui/panneau-lateral';
import { Commande, COULEURS_COMMANDE, Stock } from '../logistique.modeles';
import { LogistiqueService } from '../logistique.service';

/**
 * Page /logistique/approvisionnements (maquette LG7) : stock du matériel avec ses seuils, commandes « à commander »,
 * « commandée », « reçue » (la quantité s'ajoute au stock) ou « annulée », et panneau de nouvelle commande.
 */
@Component({
  selector: 'app-approvisionnements-logistique',
  imports: [DatePipe, FormsModule, PanneauLateral],
  templateUrl: './approvisionnements-logistique.html',
})
export class ApprovisionnementsLogistique {
  private readonly service = inject(LogistiqueService);
  readonly couleurs = COULEURS_COMMANDE;
  private readonly rechargement = signal(0);

  readonly onglet = signal<'COMMANDES' | 'STOCK'>('COMMANDES');
  readonly stocks = toSignal(toObservable(this.rechargement).pipe(switchMap(() => this.service.stocks().pipe(catchError(() => of([] as Stock[]))))),
    { initialValue: [] as Stock[] });
  readonly commandes = toSignal(
    toObservable(this.rechargement).pipe(switchMap(() => this.service.commandes().pipe(catchError(() => of([] as Commande[] | null))))),
    { initialValue: null as Commande[] | null });

  readonly messageSucces = signal<string | null>(null);
  readonly messageErreur = signal<string | null>(null);

  // --- Nouvelle commande ---
  readonly panneauOuvert = signal(false);
  readonly materielId = signal('');
  readonly designation = signal('');
  readonly quantite = signal<number | null>(null);
  readonly fournisseur = signal('');
  readonly livraison = signal('');
  readonly dejaCommandee = signal(false);
  readonly erreurs = signal<Record<string, string>>({});
  readonly envoiEnCours = signal(false);

  // --- Seuils ---
  readonly seuils = signal<Record<string, number | null>>({});

  ouvrirNouvelle(stock: Stock | null = null): void {
    this.materielId.set(stock?.id ?? '');
    this.designation.set('');
    this.quantite.set(stock && stock.seuilStock ? Math.max(stock.seuilStock - stock.quantite - stock.enCommande, 1) : null);
    this.fournisseur.set('');
    this.livraison.set('');
    this.dejaCommandee.set(false);
    this.erreurs.set({});
    this.panneauOuvert.set(true);
  }

  creer(): void {
    this.envoiEnCours.set(true);
    this.erreurs.set({});
    this.service.creerCommande({
      materielId: this.materielId() || null, designation: this.designation().trim() || null, quantite: this.quantite(),
      fournisseur: this.fournisseur().trim() || null, dateLivraisonPrevue: this.livraison() || null, dejaCommandee: this.dejaCommandee(),
    }).subscribe({
      next: (commande) => {
        this.envoiEnCours.set(false);
        this.panneauOuvert.set(false);
        this.messageSucces.set(`Commande ${commande.numero} enregistrée (${commande.libelleStatut.toLowerCase()}).`);
        this.recharger();
      },
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.erreurs.set(erreursParChamp(erreur));
        this.messageErreur.set(Object.keys(erreursParChamp(erreur)).length ? null : texteErreur(erreur));
      },
    });
  }

  changer(commande: Commande, action: 'commander' | 'recevoir' | 'annuler'): void {
    this.messageErreur.set(null);
    this.service.changerCommande(commande.id, action).subscribe({
      next: (resultat) => {
        this.messageSucces.set(action === 'recevoir' && resultat.codeMateriel
          ? `${resultat.numero} reçue : ${resultat.quantite} ajouté(s) au stock de ${resultat.codeMateriel}.`
          : `${resultat.numero} : ${resultat.libelleStatut.toLowerCase()}.`);
        this.recharger();
      },
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  seuilDe(stock: Stock): number | null {
    return stock.id in this.seuils() ? this.seuils()[stock.id] : stock.seuilStock;
  }

  modifierSeuil(stock: Stock, valeur: number | null): void {
    this.seuils.update((seuils) => ({ ...seuils, [stock.id]: valeur === null || (valeur as unknown) === '' ? null : Number(valeur) }));
  }

  enregistrerSeuil(stock: Stock): void {
    this.service.changerSeuil(stock.id, this.seuilDe(stock)).subscribe({
      next: (resultat) => {
        this.messageSucces.set(`Seuil de ${resultat.nom} : ${resultat.seuilStock ?? 'non suivi'}.`);
        this.recharger();
      },
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  private recharger(): void {
    this.rechargement.update((fois) => fois + 1);
  }
}
