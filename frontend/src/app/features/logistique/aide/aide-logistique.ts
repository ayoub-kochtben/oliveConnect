import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { GABARIT_AIDE, GuideAide, PageAide, QuestionAide } from '../../../shared/aide/page-aide';

const GUIDES: GuideAide[] = [
  {
    titre: 'Déclarer une panne ou un congé',
    page: '/logistique/calendrier',
    lien: '/logistique/calendrier',
    etapes: [
      'Ouvrez « Calendrier » et cliquez la case libre de la ressource, au premier jour d’indisponibilité.',
      'Indiquez le dernier jour et le motif (panne, révision, congé).',
      'Si la ressource est déjà dans une tournée, le conflit s’affiche : enregistrez puis choisissez une remplaçante.',
    ],
  },
  {
    titre: 'Remplacer une ressource dans une tournée',
    page: '/logistique',
    lien: '/logistique',
    etapes: [
      'Sur l’accueil, touchez un élément « Remplacer » (ou une tournée dans le calendrier).',
      'Choisissez une ressource du même type, libre ce jour-là.',
      'Indiquez le motif : le chef d’équipe et la collecte sont prévenus.',
    ],
  },
  {
    titre: 'Traiter un problème signalé par un chef d’équipe',
    page: '/logistique',
    lien: '/logistique',
    etapes: [
      'Les pannes et ressources absentes signalées sur le terrain arrivent dans « À traiter ».',
      'Répondez au chef et, pour une panne, rendez la ressource indisponible jusqu’au jour de sa réparation.',
      'Remplacez-la si la tournée en a encore besoin.',
    ],
  },
  {
    titre: 'Commander du matériel',
    page: '/logistique/approvisionnements',
    lien: '/logistique/approvisionnements',
    etapes: [
      '« Nouvelle commande » : matériel, quantité, fournisseur et date de livraison.',
      '« Commander » quand elle est passée, « Marquer reçue » à la livraison : la quantité s’ajoute au stock.',
      'Dans « Stock et seuils », fixez un seuil : en dessous, le matériel apparaît « à traiter ».',
    ],
  },
];

const QUESTIONS: QuestionAide[] = [
  {
    question: 'Quelle différence entre l’état d’une ressource et une indisponibilité ?',
    reponse: 'L’état (en panne, en révision…) est la situation durable. Une indisponibilité est une période datée : la ressource redevient proposée le lendemain de sa fin.',
  },
  {
    question: 'Pourquoi une ressource n’est pas proposée en remplacement ?',
    reponse: 'Elle est déjà dans une autre tournée ce jour-là, indisponible, archivée ou d’un autre type. Une ressource ne fait qu’une tournée par jour.',
  },
  {
    question: 'Peut-on remplacer une ressource d’une tournée en cours ?',
    reponse: 'Oui, pour une ressource absente au départ ou tombée en panne sur le terrain. Une tournée livrée ou clôturée ne change plus.',
  },
  {
    question: 'Où gérer les équipes d’ouvriers ?',
    reponse: 'Dans « Ressources », onglet « Équipes d’ouvriers » : une équipe s’affecte en un clic à une tournée, un ouvrier absent n’est pas compté.',
  },
];

/** Page /logistique/aide : guides et questions du responsable logistique. */
@Component({
  selector: 'app-aide-logistique',
  imports: [RouterLink],
  template: GABARIT_AIDE,
})
export class AideLogistique extends PageAide {
  protected readonly tousLesGuides = GUIDES;
  protected readonly toutesLesQuestions = QUESTIONS;
  protected readonly accueil = '/logistique';
  readonly titreContact = 'Un besoin pour une tournée ?';
  readonly texteContact = 'Pour changer le pressoir ou la date d’une tournée, contactez le responsable de collecte.';
}
