/** Modèles de la page « Imports » de l'administration (miroirs des classes Java du même nom). */

export type SourceImport = 'REFERENTIELS' | 'METEO' | 'MATURITE' | 'CAPACITE_PRESSOIRS';
export type ResultatImport = 'REUSSI' | 'PARTIEL' | 'FICHIER_REFUSE' | 'AUCUN_FICHIER';

export interface LigneRefusee {
  ligne: number;
  champ: string;
  valeur: string;
  raison: string;
}

export interface ImportDonnees {
  id: string;
  numero: string;
  source: SourceImport;
  libelleSource: string;
  fichier: string | null;
  debut: string;
  dureeMillisecondes: number;
  resultat: ResultatImport;
  libelleResultat: string;
  lignesLues: number;
  lignesAcceptees: number;
  lignesRefusees: number;
  raisonRefusFichier: string | null;
  refus: LigneRefusee[];
  effets: string[];
  lancePar: string | null;
  archive: string | null;
}

export interface EtatSource {
  source: SourceImport;
  libelle: string;
  systeme: string;
  dossier: string;
  fichiersAttendus: string[];
  libelleFrequence: string;
  prochainPassage: string | null;
  fichiersEnAttente: number;
  dernier: ImportDonnees | null;
  format: { nom: string; type: string; regle: string }[];
}

export interface VerificationFichier {
  fichier: string;
  raisonRefusFichier: string | null;
  lignesLues: number;
  lignesAcceptees: number;
  lignesRefusees: number;
  refus: LigneRefusee[];
}

export interface PageImports {
  elements: ImportDonnees[];
  page: number;
  taille: number;
  totalElements: number;
  totalPages: number;
}

export const SOURCES: { code: SourceImport; libelle: string }[] = [
  { code: 'REFERENTIELS', libelle: 'Référentiels' },
  { code: 'METEO', libelle: 'Météo' },
  { code: 'MATURITE', libelle: 'Maturité' },
  { code: 'CAPACITE_PRESSOIRS', libelle: 'Capacité des pressoirs' },
];

export const RESULTATS: { code: ResultatImport; libelle: string }[] = [
  { code: 'REUSSI', libelle: 'Réussi' },
  { code: 'PARTIEL', libelle: 'Partiel' },
  { code: 'FICHIER_REFUSE', libelle: 'Fichier refusé' },
  { code: 'AUCUN_FICHIER', libelle: 'Aucun fichier' },
];

export const COULEURS_RESULTAT: Record<ResultatImport, string> = {
  REUSSI: 'bg-olive-100 text-olive-900',
  PARTIEL: 'bg-amber-100 text-amber-800',
  FICHIER_REFUSE: 'bg-red-100 text-red-800',
  AUCUN_FICHIER: 'bg-gray-100 text-gray-700',
};
