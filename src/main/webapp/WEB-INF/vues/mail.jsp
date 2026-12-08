<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="o" uri="/outils" %>
<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="csrf" content="${o:html(sessionScope.csrfJeton)}">
  <meta name="contexte" content="${pageContext.request.contextPath}">
  <title>Messagerie · Mailly</title>
  <link rel="icon" href="data:,">
  <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css">
</head>
<body>
<%@ include file="entete.jspf" %>

<div class="page">
  <aside class="colonne etroite">
    <button type="button" class="bouton" id="boutonNouveau">Nouveau message</button>
    <div class="titre-section">Dossiers</div>
    <div id="listeDossiers"></div>
  </aside>

  <section class="colonne moyenne">
    <ul class="liste" id="listeMessages"></ul>
    <div class="pagination">
      <button type="button" class="bouton secondaire" id="pagePrecedente">‹ Plus récents</button>
      <span class="discret" id="infoPage"></span>
      <button type="button" class="bouton secondaire" id="pageSuivante">Plus anciens ›</button>
    </div>
  </section>

  <main class="zone" id="zoneLecture">
    <p class="discret" id="messageVide">Sélectionnez un message pour le lire.</p>
    <article id="lecture" class="masque">
      <div class="entete-message">
        <h2 id="lectureSujet"></h2>
        <div><strong>De :</strong> <span id="lectureExpediteur"></span></div>
        <div><strong>À :</strong> <span id="lectureDestinataires"></span></div>
        <div id="ligneCopie"><strong>Cc :</strong> <span id="lectureCopie"></span></div>
        <div class="discret" id="lectureDate"></div>
      </div>
      <div class="corps-message" id="lectureCorps"></div>
      <div class="pieces" id="lecturePieces"></div>
      <div class="commandes">
        <button type="button" class="bouton secondaire" id="boutonRepondre">Répondre</button>
        <button type="button" class="bouton secondaire" id="boutonTransferer">Transférer</button>
        <button type="button" class="bouton danger" id="boutonSupprimer">Supprimer</button>
      </div>
    </article>
  </main>
</div>

<div class="fenetre-fond masque" id="fenetreRedaction" role="dialog" aria-modal="true" aria-labelledby="titreRedaction">
  <form class="fenetre" id="formulaireRedaction">
    <h2 id="titreRedaction">Nouveau message</h2>
    <p class="erreur masque" id="erreurRedaction" role="alert"></p>

    <label for="champDestinataires">À (séparer les adresses par des virgules)</label>
    <input id="champDestinataires" name="destinataires" type="text">

    <label for="champCopie">Cc</label>
    <input id="champCopie" name="copie" type="text">

    <label for="champSujet">Sujet</label>
    <input id="champSujet" name="sujet" type="text" maxlength="255">

    <label for="champCorps">Message</label>
    <textarea id="champCorps" name="corps" rows="10"></textarea>

    <label for="champFichiers">Pièces jointes (10 Mo par fichier, 25 Mo au total)</label>
    <input id="champFichiers" name="fichiers" type="file" multiple>

    <div class="actions">
      <button type="button" class="bouton secondaire" id="boutonAnnuler">Annuler</button>
      <button type="button" class="bouton secondaire" id="boutonBrouillon">Enregistrer le brouillon</button>
      <button type="submit" class="bouton" id="boutonEnvoyer">Envoyer</button>
    </div>
  </form>
</div>

<script src="${pageContext.request.contextPath}/js/commun.js"></script>
<script src="${pageContext.request.contextPath}/js/mail.js"></script>
</body>
</html>
