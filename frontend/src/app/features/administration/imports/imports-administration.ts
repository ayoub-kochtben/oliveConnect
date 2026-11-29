import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, combineLatest, of, switchMap } from 'rxjs';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { Pagination } from '../../../shared/ui/pagination';
import { PanneauLateral } from '../../../shared/ui/panneau-lateral';
import { COULEURS_RESULTAT, EtatSource, ImportDonnees, PageImports, RESULTATS, ResultatImport, SOURCES, SourceImport } from './imports.modeles';
import { ImportsService } from './imports.service';

/**
 * Page /administration/imports (maquettes IM1 et IM2) : état de chaque source (dernier import, prochain passage,
 * fichiers en attente), lancement à la main, journal filtré et paginé, et fiche d'un import avec ses lignes refusées.
 */
@Component({
  selector: 'app-imports-administration',
  imports: [DatePipe, RouterLink, Pagination, PanneauLateral],
  templateUrl: './imports-administration.html',
})
export class ImportsAdministration {
  private readonly service = inject(ImportsService);
  readonly couleurs = COULEURS_RESULTAT;
  readonly sourcesDisponibles = SOURCES;
  readonly resultats = RESULTATS;

  private readonly rechargement = signal(0);
  readonly source = signal<SourceImport | null>(null);
  readonly resultat = signal<ResultatImport | null>(null);
  readonly page = signal(0);
  readonly messageSucces = signal<string | null>(null);
  readonly messageErreur = signal<string | null>(null);
  readonly lancementEnCours = signal(false);
  readonly selection = signal<ImportDonnees | null>(null);

  readonly sources = toSignal(
    toObservable(this.rechargement).pipe(switchMap(() => this.service.sources().pipe(catchError(() => of([] as EtatSource[]))))),
    { initialValue: [] as EtatSource[] },
  );

  readonly journal = toSignal(
    combineLatest([toObservable(this.source), toObservable(this.resultat), toObservable(this.page), toObservable(this.rechargement)]).pipe(
      switchMap(([source, resultat, page]) => this.service.journal(source, resultat, page).pipe(catchError(() => of(null as PageImports | null))))),
    { initialValue: null as PageImports | null },
  );

  filtrerSource(valeur: string): void {
    this.source.set((valeur || null) as SourceImport | null);
    this.page.set(0);
  }

  filtrerResultat(valeur: string): void {
    this.resultat.set((valeur || null) as ResultatImport | null);
    this.page.set(0);
  }

  lancer(source: SourceImport | null): void {
    this.lancementEnCours.set(true);
    this.messageErreur.set(null);
    (source ? this.service.lancer(source) : this.service.lancerTout()).subscribe({
      next: (imports) => {
        this.lancementEnCours.set(false);
        const fichiers = imports.filter((trace) => trace.resultat !== 'AUCUN_FICHIER');
        this.messageSucces.set(fichiers.length === 0 ? 'Aucun fichier en attente.'
          : `${fichiers.length} fichier(s) importé(s) : ${fichiers.map((trace) => `${trace.numero} ${trace.libelleResultat.toLowerCase()}`).join(', ')}.`);
        this.rechargement.update((fois) => fois + 1);
      },
      error: (erreur: HttpErrorResponse) => {
        this.lancementEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }

  telechargerRefus(trace: ImportDonnees): void {
    this.service.refus(trace.id).subscribe((contenu) => {
      const lien = document.createElement('a');
      lien.href = URL.createObjectURL(contenu);
      lien.download = `refus-${trace.numero}.csv`;
      lien.click();
      URL.revokeObjectURL(lien.href);
    });
  }

  duree(millisecondes: number): string {
    return millisecondes < 1000 ? `${millisecondes} ms` : `${(millisecondes / 1000).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} s`;
  }
}
