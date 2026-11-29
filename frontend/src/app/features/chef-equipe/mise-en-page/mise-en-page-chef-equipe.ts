import { Component, effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthentificationService } from '../../../core/authentification/authentification.service';
import { Logo } from '../../../shared/logo/logo';
import { BandeauNotification } from '../../../shared/notifications/bandeau-notification';
import { ClocheNotifications } from '../../../shared/notifications/cloche-notifications';
import { VisiteGuidee } from '../../../shared/visite-guidee/visite-guidee';
import { ETAPES_VISITE_CHEF_EQUIPE, VisiteChefEquipe } from '../visite/visite-chef-equipe';

/**
 * Cadre de l'espace du chef d'équipe (maquettes CH1 à CH8).
 * Utilisé au verger, sur téléphone : barre de 4 onglets en bas sur téléphone, menu en haut sur ordinateur
 * (même cadre que l'espace du pressoir).
 */
@Component({
  selector: 'app-mise-en-page-chef-equipe',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Logo, ClocheNotifications, BandeauNotification, VisiteGuidee],
  templateUrl: './mise-en-page-chef-equipe.html',
})
export class MiseEnPageChefEquipe {
  readonly authentification = inject(AuthentificationService);
  readonly visite = inject(VisiteChefEquipe);
  readonly etapesVisite = ETAPES_VISITE_CHEF_EQUIPE;
  private readonly router = inject(Router);
  private readonly parametres = toSignal(inject(ActivatedRoute).queryParamMap);

  readonly menu = [
    { libelle: 'Aujourd’hui', adresse: '/chef-equipe', exact: true, visite: 'aujourdhui', icone: 'M8 2v4M16 2v4M3 10h18M5 6h14a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z' },
    { libelle: 'Tournées', adresse: '/chef-equipe/tournees', exact: false, visite: 'tournees', icone: 'M3 17h2l2-5h8l2 5h2M7 17a2 2 0 1 0 0 .01M17 17a2 2 0 1 0 0 .01M9 12V7h6v5' },
    { libelle: 'Signaler', adresse: '/chef-equipe/signaler', exact: false, visite: 'signaler', icone: 'M12 9v4M12 17h.01M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z' },
    { libelle: 'Aide', adresse: '/chef-equipe/aide', exact: false, visite: 'aide', icone: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6v.6M12 17h.01' },
  ];

  constructor() {
    this.visite.charger();
    effect(() => {
      if (this.parametres()?.get('visite') === '1') {
        this.visite.commencer();
        this.router.navigate([], { queryParams: { visite: null }, queryParamsHandling: 'merge', replaceUrl: true });
      }
    });
  }

  aideDeLEcran(): { depuis: string } {
    return { depuis: this.router.url.split('?')[0] };
  }
}
