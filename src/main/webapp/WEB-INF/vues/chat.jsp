<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="o" uri="/outils" %>
<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="csrf" content="${o:html(sessionScope.csrfJeton)}">
  <meta name="contexte" content="${pageContext.request.contextPath}">
  <meta name="utilisateur-id" content="${sessionScope.utilisateur.id}">
  <title>Chat · Mailly</title>
  <link rel="icon" href="data:,">
  <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css">
</head>
<body>
<%@ include file="entete.jspf" %>

<div class="page">
  <aside class="colonne moyenne">
    <div class="titre-section">&nbsp;Conversations</div>
    <ul class="liste" id="listeConversations"></ul>
    <div class="titre-section">&nbsp;Contacts</div>
    <ul class="liste" id="listeContacts"></ul>
  </aside>

  <section class="conversation">
    <div class="entete" id="enteteConversation">Choisissez un contact pour discuter</div>
    <div class="fil" id="filMessages" aria-live="polite"></div>
    <div class="indicateur" id="indicateurEcriture"></div>
    <form class="saisie" id="formulaireMessage">
      <textarea id="champMessage" maxlength="4000" aria-label="Message"
                placeholder="Écrire un message… (Entrée pour envoyer)" disabled></textarea>
      <button type="submit" class="bouton" id="boutonEnvoyerMessage" disabled>Envoyer</button>
    </form>
  </section>
</div>

<script src="${pageContext.request.contextPath}/js/commun.js"></script>
<script src="${pageContext.request.contextPath}/js/chat.js"></script>
</body>
</html>
