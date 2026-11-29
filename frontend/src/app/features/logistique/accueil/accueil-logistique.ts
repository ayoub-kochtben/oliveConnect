import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, combineLatest, of, switchMap } from 'rxjs';

import { NotificationsService } from '../../../core/notifications/notifications.service';
import { AccueilLogistique, ATraiter, ICONES_RESSOURCE } from '../logistique.modeles';
import { LogistiqueService } from '../logistique.service';
import { PanneauProbleme } from '../panneaux/panneau-probleme';
import { PanneauRemplacement } from '../panneaux/panneau-remplacement';
import { VisiteLogistique } from '../visite/visite-logistique';

/**
 * Page /logistique (maquette LG1) : ressources libres aujourd'hui et demain, ressources indisponibles, ce qui est
 * « à traiter » (conflit → remplacement, problème signalé → traitement, stock bas → approvisionnements) et la charge
 * des 3 prochains jours. Se relit à chaque notification reçue.
 */
@Component({
  selector: 'app-accueil-logistique',
  imports: [DatePipe, RouterLink, PanneauProbleme, PanneauRemplacement],
  templateUrl: './accueil-logistique.html',
})
export class PageAccueilLogistique {
  private readonly service = inject(LogistiqueService);
  readonly visite = inject(VisiteLogistique);
  readonly icones = ICONES_RESSOURCE;
  private readonly rechargement = signal(0);

  readonly accueil = toSignal(
    combineLatest([toObservable(this.rechargement), toObservable(inject(NotificationsService).derniereRecue)]).pipe(
      switchMap(() => this.service.accueil().pipe(catchError(() => of(null as AccueilLogistique | null))))),
    { initialValue: null as AccueilLogistique | null },
  );

  readonly probleme = signal<ATraiter | null>(null);
  readonly remplacement = signal<{ tourneeId: string; ressourceId: string } | null>(null);
  readonly messageSucces = signal<string | null>(null);

  ouvrir(element: ATraiter): void {
    if (element.type === 'CONFLIT' && element.tourneeId && element.ressourceId) {
      this.remplacement.set({ tourneeId: element.tourneeId, ressourceId: element.ressourceId });
    } else if (element.type === 'PROBLEME') {
      this.probleme.set(element);
    }
  }

  remplacerDepuisProbleme(): void {
    const element = this.probleme();
    if (element?.tourneeId && element.ressourceId) {
      this.probleme.set(null);
      this.remplacement.set({ tourneeId: element.tourneeId, ressourceId: element.ressourceId });
    }
  }

  termine(message: string): void {
    this.probleme.set(null);
    this.remplacement.set(null);
    this.messageSucces.set(message);
    this.rechargement.update((fois) => fois + 1);
  }

  classesElement(element: ATraiter): string {
    return element.type === 'STOCK' ? 'border-amber-200 bg-amber-50 text-amber-800' : 'border-red-200 bg-red-50 text-red-800';
  }

  action(element: ATraiter): string {
    return { CONFLIT: 'Remplacer ›', PROBLEME: 'Traiter ›', STOCK: 'Commander ›' }[element.type];
  }
}
