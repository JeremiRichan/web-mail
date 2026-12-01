<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="o" uri="/outils" %>
<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="csrf" content="${o:html(sessionScope.csrfJeton)}">
  <meta name="contexte" content="${pageContext.request.contextPath}">
  <title>Appels vidéo · Mailly</title>
  <link rel="icon" href="data:,">
  <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css">
</head>
<body>
<%@ include file="entete.jspf" %>

<div class="page">
  <aside class="colonne moyenne">
    <div class="titre-section">&nbsp;Contacts</div>
    <ul class="liste" id="listeContactsAppel"></ul>
    <div class="titre-section">&nbsp;Historique</div>
    <ul class="liste" id="historiqueAppels"></ul>
  </aside>

  <main class="zone">
    <div class="scene">
      <video class="distante" id="videoDistante" autoplay playsinline></video>
      <video class="locale" id="videoLocale" autoplay playsinline muted></video>
    </div>

    <div class="statut-appel" id="statutAppel" role="status">Connexion au serveur d'appels…</div>

    <div class="commandes">
      <button type="button" class="bouton danger masque" id="boutonRaccrocher">Raccrocher</button>
      <button type="button" class="bouton secondaire masque" id="boutonMicro">Couper le micro</button>
      <button type="button" class="bouton secondaire masque" id="boutonCamera">Couper la caméra</button>
    </div>
    <p class="discret">Votre numéro d'appel : <strong id="monExtension">…</strong></p>
  </main>
</div>

<div class="fenetre-fond masque" id="fenetreAppelEntrant" role="dialog" aria-modal="true" aria-labelledby="titreAppelEntrant">
  <div class="fenetre">
    <h2 id="titreAppelEntrant">Appel entrant</h2>
    <p id="texteAppelEntrant"></p>
    <div class="actions">
      <button type="button" class="bouton danger" id="boutonRefuser">Refuser</button>
      <button type="button" class="bouton" id="boutonAccepter">Accepter</button>
    </div>
  </div>
</div>

<script src="${pageContext.request.contextPath}/js/commun.js"></script>
<script src="${pageContext.request.contextPath}/js/sip.min.js"></script>
<script src="${pageContext.request.contextPath}/js/appel.js"></script>
</body>
</html>
