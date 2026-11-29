import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, combineLatest, of, switchMap } from 'rxjs';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { NotificationsService } from '../../../core/notifications/notifications.service';
import {
  apparenceCase, Calendrier, CaseCalendrier, ICONES_RESSOURCE, Indisponibilite, jour, LigneCalendrier, lundi, TypeRessource, TYPES_RESSOURCE,
} from '../logistique.modeles';
import { LogistiqueService } from '../logistique.service';
import { PanneauIndisponibilite } from '../panneaux/panneau-indisponibilite';
import { PanneauRemplacement } from '../panneaux/panneau-remplacement';

/**
 * Page /logistique/calendrier (maquettes LG2, LG3, LG4 et LG8) : grille faite maison ressources × 7 jours sur ordinateur,
 * liste du jour sur téléphone. Une case libre ouvre une nouvelle indisponibilité, une tournée ouvre le remplacement de la
 * ressource. Les conflits (ressource indisponible mais affectée) sont signalés en ambre.
 */
@Component({
  selector: 'app-calendrier-ressources',
  imports: [DatePipe, PanneauIndisponibilite, PanneauRemplacement],
  templateUrl: './calendrier-ressources.html',
})
export class CalendrierRessources {
  private readonly service = inject(LogistiqueService);
  readonly icones = ICONES_RESSOURCE;
  readonly types = TYPES_RESSOURCE;
  readonly apparence = apparenceCase;
  readonly aujourdhui = jour();

  readonly debutSemaine = signal(lundi(new Date()));
  readonly type = signal<TypeRessource | null>(null);
  /** Jour affiché sur téléphone. */
  readonly jourChoisi = signal(jour());
  private readonly rechargement = signal(0);
  readonly messageErreur = signal<string | null>(null);
  readonly messageSucces = signal<string | null>(null);

  readonly periode = computed(() => ({ du: jour(0, this.debutSemaine()), au: jour(6, this.debutSemaine()) }));

  readonly calendrier = toSignal(
    combineLatest([toObservable(this.periode), toObservable(this.type), toObservable(this.rechargement),
      toObservable(inject(NotificationsService).derniereRecue)]).pipe(
      switchMap(([periode, type]) => this.service.calendrier(periode.du, periode.au, type).pipe(
        catchError((erreur: HttpErrorResponse) => {
          this.messageErreur.set(texteErreur(erreur));
          return of(null as Calendrier | null);
        })))),
    { initialValue: null as Calendrier | null },
  );

  readonly indisponibilites = toSignal(
    toObservable(this.rechargement).pipe(switchMap(() => this.service.indisponibilites().pipe(catchError(() => of([] as Indisponibilite[]))))),
    { initialValue: [] as Indisponibilite[] },
  );

  /** Sur téléphone : chaque ressource avec sa case du jour choisi. */
  readonly duJour = computed(() => (this.calendrier()?.lignes ?? []).map((ligne) => ({
    ligne, laCase: ligne.cases.find((candidate) => candidate.date === this.jourChoisi()) ?? null,
  })));

  /** Panneaux ouverts. */
  readonly nouvelle = signal<{ ressourceId: string | null; date: string | null } | null>(null);
  readonly remplacement = signal<{ tourneeId: string; ressourceId: string } | null>(null);

  changerSemaine(decalage: number): void {
    const debut = new Date(this.debutSemaine());
    debut.setDate(debut.getDate() + decalage * 7);
    this.debutSemaine.set(debut);
    this.jourChoisi.set(jour(0, debut));
  }

  cetteSemaine(): void {
    this.debutSemaine.set(lundi(new Date()));
    this.jourChoisi.set(jour());
  }

  changerJour(decalage: number): void {
    const date = new Date(`${this.jourChoisi()}T12:00:00`);
    date.setDate(date.getDate() + decalage);
    const nouveau = jour(0, date);
    this.jourChoisi.set(nouveau);
    const { du, au } = this.periode();
    if (nouveau < du || nouveau > au) this.debutSemaine.set(lundi(date));
  }

  /** Clic sur une case : tournée → remplacement ; case libre (aujourd'hui ou plus tard) → indisponibilité. */
  ouvrirCase(ligne: LigneCalendrier, laCase: CaseCalendrier | null): void {
    if (!laCase) return;
    if (laCase.tourneeId && (laCase.statutTournee === 'PLANIFIEE' || laCase.statutTournee === 'EN_COURS')) {
      this.remplacement.set({ tourneeId: laCase.tourneeId, ressourceId: ligne.ressourceId });
    } else if (!laCase.tourneeId && !laCase.indisponibiliteId && laCase.date >= this.aujourdhui) {
      this.nouvelle.set({ ressourceId: ligne.ressourceId, date: laCase.date });
    }
  }

  apresEnregistrement(resultat: { ressourceId: string; tourneeIds: string[] }): void {
    this.nouvelle.set(null);
    this.recharger();
    if (resultat.tourneeIds.length > 0) {
      this.messageSucces.set('Indisponibilité enregistrée. La ressource est encore affectée à une tournée : choisissez une remplaçante.');
      this.remplacement.set({ tourneeId: resultat.tourneeIds[0], ressourceId: resultat.ressourceId });
    } else {
      this.messageSucces.set('Indisponibilité enregistrée : la ressource n’est plus proposée ces jours-là.');
    }
  }

  apresRemplacement(message: string): void {
    this.remplacement.set(null);
    this.messageSucces.set(message);
    this.recharger();
  }

  annuler(periode: Indisponibilite): void {
    this.service.annulerIndisponibilite(periode.id).subscribe({
      next: () => {
        this.messageSucces.set(`Indisponibilité de ${periode.codeRessource} annulée.`);
        this.recharger();
      },
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  private recharger(): void {
    this.rechargement.update((fois) => fois + 1);
  }
}
