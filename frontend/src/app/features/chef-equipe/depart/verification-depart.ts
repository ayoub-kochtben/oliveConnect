import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { ChefEquipeService } from '../chef-equipe.service';
import { Affectation, ICONES_RESSOURCE, Tournee, tonnes } from '../chef-equipe.modeles';

interface LigneControle {
  affectation: Affectation;
  present: boolean;
  commentaire: string;
}

interface LignePresence {
  nomEquipe: string;
  prevus: number;
  presents: number;
}

/**
 * Page /chef-equipe/tournees/:id/depart (maquette CH2) : le chef coche les ressources présentes et indique les ouvriers
 * présents par équipe, puis confirme le départ. Une ressource absente prévient la logistique et la collecte.
 */
@Component({
  selector: 'app-verification-depart',
  imports: [FormsModule, RouterLink],
  templateUrl: './verification-depart.html',
})
export class VerificationDepart {
  private readonly service = inject(ChefEquipeService);
  private readonly router = inject(Router);
  readonly tourneeId = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  readonly icones = ICONES_RESSOURCE;
  readonly tonnes = tonnes;

  readonly tournee = signal<Tournee | null>(null);
  readonly controles = signal<LigneControle[]>([]);
  readonly presences = signal<LignePresence[]>([]);
  readonly commentaire = signal('');
  readonly envoiEnCours = signal(false);
  readonly messageErreur = signal<string | null>(null);

  readonly absentes = computed(() => this.controles().filter((ligne) => !ligne.present));

  constructor() {
    this.service.tournee(this.tourneeId).subscribe({
      next: (tournee) => {
        this.tournee.set(tournee);
        this.controles.set(tournee.affectations.filter((affectation) => affectation.type !== 'OUVRIER')
          .map((affectation) => ({ affectation, present: true, commentaire: '' })));
        const equipes = new Map<string, number>();
        tournee.affectations.filter((affectation) => affectation.type === 'OUVRIER').forEach((ouvrier) => {
          const nom = ouvrier.nomEquipe ?? 'Ouvriers sans équipe';
          equipes.set(nom, (equipes.get(nom) ?? 0) + 1);
        });
        this.presences.set([...equipes].map(([nomEquipe, prevus]) => ({ nomEquipe, prevus, presents: prevus })));
      },
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  basculer(ligne: LigneControle): void {
    this.controles.update((lignes) => lignes.map((existante) => existante === ligne ? { ...existante, present: !existante.present } : existante));
  }

  changerCommentaire(ligne: LigneControle, texte: string): void {
    this.controles.update((lignes) => lignes.map((existante) => existante === ligne ? { ...existante, commentaire: texte } : existante));
  }

  changerPresents(ligne: LignePresence, nombre: number): void {
    this.presences.update((lignes) => lignes.map((existante) => existante === ligne ? { ...existante, presents: Number(nombre) } : existante));
  }

  nombres(prevus: number): number[] {
    return Array.from({ length: prevus + 1 }, (_, rang) => prevus - rang);
  }

  confirmer(): void {
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    this.service.demarrer(this.tourneeId, {
      controles: this.controles().map((ligne) => ({ ressourceId: ligne.affectation.ressourceId, present: ligne.present, commentaire: ligne.commentaire.trim() || null })),
      presences: this.presences().map((ligne) => ({ nomEquipe: ligne.nomEquipe, presents: ligne.presents })),
      commentaire: this.commentaire().trim() || null,
    }).subscribe({
      next: () => this.router.navigate(['/chef-equipe/tournees', this.tourneeId]),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
