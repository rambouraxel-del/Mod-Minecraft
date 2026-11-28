# Tricératops — IA adulte (spécification validée)

État : règles de gameplay validées le 28 novembre 2026. Les pourcentages ci-dessous sont des **valeurs de départ à équilibrer en jeu**, pas des résultats déjà testés.

## Contexte
Mod Minecraft sous Fabric + GeckoLib. À ce jour, les modèles, textures et animations disponibles concernent **uniquement le Tricératops adulte** et sont encore à importer depuis la machine locale : ils ne figurent pas dans ce dépôt. Ne pas recréer ni remplacer les assets existants. Avant d'écrire le code Java, identifier la version exacte de Minecraft, Fabric, GeckoLib et la structure réelle des fichiers d'assets.

## Troupeaux
- Composition cible : 1 à 3 mâles, dont un dominant et d'éventuels dominés ; 2 à 5 femelles.
- Un adulte isolé peut rejoindre un troupeau disposant d'une place libre.
- Un mâle rejoint comme dominé et respecte la hiérarchie en place ; une femelle s'intègre directement.
- Les membres suivent le groupe tout en gardant une séparation raisonnable ; éviter que tous les membres recalculent une destination chaque tick.
- Excédent de mâles ou de femelles : dispersion et recherche d'un autre troupeau ou création d'un groupe, selon règles de composition.
- Un seul mâle dominant se reproduit avec les femelles du groupe.

## Dominance
- Les mâles dominés peuvent défier le dominant, chacun à son tour, avec un délai minimal entre les défis.
- Tentative de défi **par jour Minecraft** : 5 % si dominant en bonne santé, 15 % légèrement blessé, 35 % gravement blessé. Probabilité réelle modulée par la santé et les chances estimées de victoire du challenger.
- Ne pas déclencher des défis en boucle. Définir un cooldown configurable.
- Le duel s'arrête normalement quand l'un des combattants descend vers 20 % de sa vie : il abandonne avant la mort.
- Chaque coup peut créer une blessure. Une blessure mortelle reste possible, avec une faible probabilité, et provoque une dégradation progressive de la santé pouvant entraîner la mort ultérieurement.
- Le vainqueur prend ou conserve la position dominante. Les perdants survivants peuvent rester dominés, selon place disponible.
- Le vieillissement affaiblit progressivement (vie, dégâts, vitesse), sans décès automatique de vieillesse ; les individus très affaiblis peuvent être laissés derrière.

## Survie et prédation
- Besoins de nourriture (végétation) et d'eau (sources d'eau compatibles).
- Face à une menace, calculer une estimation légère de la probabilité de victoire en fonction de la puissance et du nombre de prédateurs, de la santé du Tricératops et du nombre/état de ses alliés proches.
- Fuir lorsque les chances sont faibles, combattre lorsqu'elles sont meilleures. Un individu seul et blessé fuit plus facilement ; un groupe en forme peut se défendre.
- Les comportements de survie urgents interrompent les tâches de priorité inférieure.

## Reproduction et âges — à intégrer ensuite
- Cycle bébé → juvénile → subadulte → adulte ; reproduction par œufs et incubation.
- Une femelle ne se reproduit pas tant que son petit est encore bébé proche ; reprise possible lorsqu'il atteint le stade subadulte (règle temporelle à confirmer pendant implémentation).
- **Pas de modèles ni d'animations des jeunes pour le moment** ; développer et tester l'IA adulte d'abord. Ne pas afficher artificiellement des petits avec le modèle adulte sans validation.

## Architecture et performance
- Séparer état de l'entité (santé, âge, sexe, groupe, dominance, blessure, cooldown) des décisions d'IA.
- Éviter scans mondiaux par tick ; limiter les recherches de voisins, mettre en cache et répartir les mises à jour.
- Utiliser une machine à états/priorités pour éviter les oscillations fuite/combat et troupeau/duel.
- Conserver les données nécessaires à la sauvegarde et au rechargement du monde.
- Ajouter des paramètres configurables pour les probabilités et cooldowns.
- Intégrer GeckoLib en réutilisant les noms et animations *réellement* présents dans les assets.

## Tests de validation
1. Faire apparaître des adultes isolés, former un troupeau et respecter ses limites.
2. Créer un groupe avec dominant et dominés, provoquer un défi, observer abandon, changement éventuel de dominant, cooldown et blessures.
3. Confronter un individu seul puis un troupeau à différents prédateurs ; vérifier fuite/combat et absence de comportement oscillant.
4. Sauvegarder/recharger : groupe, dominance et blessures doivent persister.
5. Tester avec plusieurs troupeaux pour mesurer l'impact performances.

## Travail à effectuer par Claude
1. Inspecter le code et les assets disponibles **localement** ; signaler tout élément manquant et versions nécessaires, sans inventer d'API.
2. Mettre en place un squelette Fabric/GeckoLib minimal **compatible avec les versions réellement utilisées**.
3. Importer les assets adulte, configurer le rendu et les animations.
4. Implémenter l'IA adulte progressivement avec tests / commandes de débogage et démontrer les trois scénarios ci-dessus.
5. Produire un mod compilable et la documentation de lancement. Ne pas prétendre qu'il est testé sans compilation ou exécution réelle.
