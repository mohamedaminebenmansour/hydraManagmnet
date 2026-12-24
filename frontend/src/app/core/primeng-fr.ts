import { Translation } from 'primeng/api';

// PrimeNG French translation (calendar, and what a screen reader says for a button that shows only a sign: « Fermer », « Page suivante »).
export const PRIMENG_FR: Translation = {
  firstDayOfWeek: 1,
  dayNames: ['dimanche', 'lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi'],
  dayNamesShort: ['dim.', 'lun.', 'mar.', 'mer.', 'jeu.', 'ven.', 'sam.'],
  dayNamesMin: ['D', 'L', 'M', 'M', 'J', 'V', 'S'],
  monthNames: ['janvier', 'février', 'mars', 'avril', 'mai', 'juin',
               'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'],
  monthNamesShort: ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin',
                    'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'],
  today: "Aujourd'hui",
  clear: 'Effacer',
  dateFormat: 'dd/mm/yy',
  weekHeader: 'Sem.',
  aria: {
    trueLabel: 'Oui', falseLabel: 'Non', nullLabel: 'Pas choisi', star: '1 étoile', stars: '{star} étoiles',
    selectAll: 'Tout est choisi', unselectAll: 'Rien n\'est choisi', close: 'Fermer', previous: 'Précédent', next: 'Suivant', navigation: 'Navigation',
    scrollTop: 'Revenir en haut', moveTop: 'Mettre tout en haut', moveUp: 'Monter', moveDown: 'Descendre', moveBottom: 'Mettre tout en bas',
    moveToTarget: 'Ajouter', moveToSource: 'Retirer', moveAllToTarget: 'Tout ajouter', moveAllToSource: 'Tout retirer',
    pageLabel: 'Page {page}', firstPageLabel: 'Première page', lastPageLabel: 'Dernière page', nextPageLabel: 'Page suivante',
    prevPageLabel: 'Page précédente', previousPageLabel: 'Page précédente', rowsPerPageLabel: 'Lignes par page',
    jumpToPageDropdownLabel: 'Choisir la page', jumpToPageInputLabel: 'Écrire la page',
    selectRow: 'Ligne choisie', unselectRow: 'Ligne pas choisie', expandRow: 'Ligne ouverte', collapseRow: 'Ligne fermée',
    showFilterMenu: 'Ouvrir les filtres', hideFilterMenu: 'Fermer les filtres', filterOperator: 'Toutes les conditions, ou une seule', filterConstraint: 'Condition du filtre',
    editRow: 'Modifier la ligne', saveEdit: 'Enregistrer', cancelEdit: 'Annuler', listView: 'Liste', gridView: 'Vignettes',
    slide: 'Image', slideNumber: '{slideNumber}', zoomImage: 'Agrandir l\'image', zoomIn: 'Agrandir', zoomOut: 'Réduire',
    rotateRight: 'Tourner à droite', rotateLeft: 'Tourner à gauche', listLabel: 'Choix possibles', selectColor: 'Choisir une couleur',
    removeLabel: 'Retirer', browseFiles: 'Choisir des fichiers', maximizeLabel: 'Plein écran', minimizeLabel: 'Réduire la fenêtre',
  },
};
