import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, of, switchMap } from 'rxjs';

import { AuthentificationService } from '../../../core/authentification/authentification.service';
import { texteErreur } from '../../../core/erreurs/message-erreur';
import { NotificationsService } from '../../../core/notifications/notifications.service';
import { ChefEquipeService } from '../chef-equipe.service';
import { COULEURS_STATUT_TOURNEE, etapesActives, etatEtape, ICONES_RESSOURCE, Tournee, tonnes } from '../chef-equipe.modeles';
import { VisiteChefEquipe } from '../visite/visite-chef-equipe';

/**
 * Page /chef-equipe (maquettes CH1 et CH8) : la tournée du jour, prête à démarrer ou en cours, et la prochaine tournée
 * quand il n'y en a pas aujourd'hui. Se relit à chaque notification reçue (tournée modifiée, ressource remplacée…).
 */
@Component({
  selector: 'app-aujourdhui-chef-equipe',
  imports: [DatePipe, RouterLink],
  templateUrl: './aujourdhui-chef-equipe.html',
})
export class AujourdhuiChefEquipe {
  private readonly service = inject(ChefEquipeService);
  private readonly notifications = inject(NotificationsService);
  readonly authentification = inject(AuthentificationService);
  readonly visite = inject(VisiteChefEquipe);
  readonly couleurs = COULEURS_STATUT_TOURNEE;
  readonly icones = ICONES_RESSOURCE;
  readonly etatEtape = etatEtape;
  readonly etapesActives = etapesActives;
  readonly tonnes = tonnes;
  readonly maintenant = new Date();

  readonly messageErreur = signal<string | null>(null);

  readonly duJour = toSignal(
    toObservable(this.notifications.derniereRecue).pipe(switchMap(() => this.service.tournees('AUJOURDHUI').pipe(
      catchError((erreur: HttpErrorResponse) => {
        this.messageErreur.set(texteErreur(erreur));
        return of([] as Tournee[] | null);
      })))),
    { initialValue: null as Tournee[] | null },
  );

  readonly aVenir = toSignal(this.service.tournees('A_VENIR').pipe(catchError(() => of([] as Tournee[]))),
    { initialValue: [] as Tournee[] });

  /** Ressources de la tournée, sans détailler les ouvriers (comptés par équipe). */
  ressources(tournee: Tournee): { texte: string; icone: string }[] {
    const lignes = tournee.affectations.filter((affectation) => affectation.type !== 'OUVRIER')
      .map((affectation) => ({ icone: this.icones[affectation.type], texte: affectation.code + (affectation.capaciteKg ? ` · ${tonnes(affectation.capaciteKg)}` : '') }));
    const equipes = new Map<string, number>();
    tournee.affectations.filter((affectation) => affectation.type === 'OUVRIER')
      .forEach((ouvrier) => equipes.set(ouvrier.nomEquipe ?? 'Ouvriers', (equipes.get(ouvrier.nomEquipe ?? 'Ouvriers') ?? 0) + 1));
    equipes.forEach((nombre, equipe) => lignes.push({ icone: this.icones.OUVRIER, texte: `${equipe} · ${nombre}` }));
    return lignes;
  }

  problemesOuverts(tournee: Tournee): number {
    return tournee.problemes.filter((probleme) => !probleme.traite).length;
  }
}
