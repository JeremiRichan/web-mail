<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="o" uri="/outils" %>
<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Inscription · Mailly</title>
  <link rel="icon" href="data:,">
  <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css">
</head>
<body>
<main class="carte">
  <h1>Créer un compte</h1>
  <p class="discret">Un seul compte pour la messagerie, le chat et les appels.</p>

  <p class="erreur ${empty erreur ? 'masque' : ''}" role="alert">${o:html(erreur)}</p>

  <form method="post" action="${pageContext.request.contextPath}/inscription">
    <input type="hidden" name="csrf" value="${o:html(sessionScope.csrfJeton)}">

    <label for="prenom">Prénom</label>
    <input id="prenom" name="prenom" type="text" required maxlength="80" autocomplete="given-name" value="${o:html(prenom)}">

    <label for="nom">Nom</label>
    <input id="nom" name="nom" type="text" required maxlength="80" autocomplete="family-name" value="${o:html(nom)}">

    <label for="login">Adresse mail souhaitée (identifiant@domaine)</label>
    <input id="login" name="login" type="text" required minlength="3" maxlength="320" autocomplete="username"
           pattern="[a-z0-9]([a-z0-9._\-]*[a-z0-9])?@[A-Za-z0-9.\-]+\.[A-Za-z]{2,63}"
           title="Identifiant en minuscules (lettres, chiffres, . _ -), puis @domaine"
           placeholder="prenom.nom@${o:html(hoteServeur)}"
           value="${o:html(login)}">
    <small class="discret">
      Domaine libre après « @ » (ex. ${o:html(hoteServeur)} ou votre propre domaine).
      Les domaines déjà gérés par un autre fournisseur (gmail.com, outlook.com…) sont refusés.
    </small>

    <label for="motDePasse">Mot de passe (8 caractères minimum)</label>
    <input id="motDePasse" name="motDePasse" type="password" required minlength="8" maxlength="128" autocomplete="new-password">

    <label for="confirmation">Confirmation du mot de passe</label>
    <input id="confirmation" name="confirmation" type="password" required minlength="8" maxlength="128" autocomplete="new-password">

    <button type="submit" class="bouton">Créer le compte</button>
  </form>

  <p class="discret">Déjà un compte ? <a href="${pageContext.request.contextPath}/connexion">Se connecter</a></p>
</main>
</body>
</html>