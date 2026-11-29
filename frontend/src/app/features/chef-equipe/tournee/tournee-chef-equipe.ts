import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { switchMap } from 'rxjs';

import { erreursParChamp, texteErreur } from '../../../core/erreurs/message-erreur';
import { NotificationsService } from '../../../core/notifications/notifications.service';
import { ChefEquipeService } from '../chef-equipe.service';
import { COULEURS_STATUT_TOURNEE, EtapeTournee, etatEtape, StatutRecolte, Tournee, tonnes } from '../chef-equipe.modeles';

/**
 * Page /chef-equipe/tournees/:id (maquette CH3) : avancement de la tournée et saisie, verger par verger, de la quantité
 * récoltée, de l'avancement et de l'état du verger. Un verger peut être retiré (motif). « Livrer au pressoir » ouvre CH6.
 * La page se relit à chaque notification reçue (ressource remplacée…).
 */
@Component({
  selector: 'app-tournee-chef-equipe',
  imports: [DatePipe, FormsModule, RouterLink],
  templateUrl: './tournee-chef-equipe.html',
})
export class TourneeChefEquipe {
  private readonly service = inject(ChefEquipeService);
  private readonly notifications = inject(NotificationsService);
  readonly tourneeId = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  readonly couleurs = COULEURS_STATUT_TOURNEE;
  readonly etatEtape = etatEtape;
  readonly tonnes = tonnes;
  readonly avancements = [25, 50, 75, 100];
  readonly etats: { code: StatutRecolte; libelle: string }[] = [
    { code: 'MUR', libelle: 'Mûr' }, { code: 'EN_RECOLTE', libelle: 'En récolte' }, { code: 'RECOLTE', libelle: 'Récolté' }];

  readonly tournee = signal<Tournee | null>(null);
  readonly messageErreur = signal<string | null>(null);
  readonly messageSucces = signal<string | null>(null);

  /** Verger ouvert pour la saisie, et ses valeurs en cours de modification. */
  readonly ordreOuvert = signal<number | null>(null);
  readonly quantite = signal<number | null>(null);
  readonly avancement = signal(0);
  readonly etat = signal<StatutRecolte>('EN_RECOLTE');
  readonly erreurs = signal<Record<string, string>>({});
  readonly envoiEnCours = signal(false);

  /** Retrait d'un verger : motif demandé dans la carte du verger. */
  readonly retraitOuvert = signal<number | null>(null);
  readonly motifRetrait = signal('');

  readonly enCours = computed(() => this.tournee()?.statut === 'EN_COURS');
  readonly toutRecolte = computed(() => (this.tournee()?.etapes ?? []).filter((etape) => !etape.retiree).every((etape) => etape.statutVerger === 'RECOLTE'));

  constructor() {
    toObservable(this.notifications.derniereRecue).pipe(switchMap(() => this.service.tournee(this.tourneeId))).subscribe({
      next: (tournee) => {
        const premiereLecture = this.tournee() === null;
        this.tournee.set(tournee);
        if (premiereLecture && tournee.statut === 'EN_COURS') {
          const suivante = tournee.etapes.find((etape) => !etape.retiree && etape.statutVerger !== 'RECOLTE');
          if (suivante) this.ouvrir(suivante);
        }
      },
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  ouvrir(etape: EtapeTournee): void {
    this.ordreOuvert.set(etape.ordre);
    this.quantite.set(etape.quantiteRecolteeKg ?? 0);
    this.avancement.set(etape.avancementPourcent ?? 0);
    this.etat.set(etape.statutVerger && etape.statutVerger !== 'NON_MUR' ? etape.statutVerger : 'EN_RECOLTE');
    this.erreurs.set({});
    this.retraitOuvert.set(null);
  }

  ajouter(kilos: number): void {
    this.quantite.set(Math.max(0, (this.quantite() ?? 0) + kilos));
  }

  choisirAvancement(pourcent: number): void {
    this.avancement.set(pourcent);
    if (pourcent === 100) this.etat.set('RECOLTE');
    else if (this.etat() === 'RECOLTE') this.etat.set('EN_RECOLTE');
  }

  choisirEtat(etat: StatutRecolte): void {
    this.etat.set(etat);
    if (etat === 'RECOLTE') this.avancement.set(100);
  }

  enregistrer(etape: EtapeTournee): void {
    this.envoiEnCours.set(true);
    this.erreurs.set({});
    this.messageErreur.set(null);
    this.service.saisir(this.tourneeId, etape.ordre, {
      quantiteRecolteeKg: this.quantite(), avancementPourcent: this.avancement(), statutVerger: this.etat(),
    }).subscribe({
      next: (tournee) => {
        this.envoiEnCours.set(false);
        this.tournee.set(tournee);
        this.messageSucces.set(`${etape.nomVerger} : ${(this.quantite() ?? 0).toLocaleString('fr-FR')} kg enregistrés, l’agriculteur est prévenu.`);
        const suivante = tournee.etapes.find((candidate) => !candidate.retiree && candidate.statutVerger !== 'RECOLTE');
        if (this.etat() === 'RECOLTE' && suivante) this.ouvrir(suivante);
        else if (this.etat() === 'RECOLTE') this.ordreOuvert.set(null);
      },
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.erreurs.set(erreursParChamp(erreur));
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }

  ouvrirRetrait(etape: EtapeTournee): void {
    this.retraitOuvert.set(etape.ordre);
    this.motifRetrait.set('');
  }

  retirer(etape: EtapeTournee): void {
    if (!this.motifRetrait().trim()) return;
    this.envoiEnCours.set(true);
    this.service.retirer(this.tourneeId, etape.ordre, this.motifRetrait().trim()).subscribe({
      next: (tournee) => {
        this.envoiEnCours.set(false);
        this.tournee.set(tournee);
        this.retraitOuvert.set(null);
        this.ordreOuvert.set(null);
        this.messageSucces.set(`${etape.nomVerger} est retiré de la tournée : sa demande sera replanifiée.`);
      },
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
