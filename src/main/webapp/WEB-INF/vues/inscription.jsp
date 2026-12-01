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

    <label for="login">Login (format identifiant@domaine)</label>
    <input id="login" name="login" type="text" required minlength="3" maxlength="80" autocomplete="username"
           pattern="[^\s@]+@[^\s@]+"
           title="Le login doit contenir '@' (ex. nom@${o:html(applicationScope.domaineMail)})"
           placeholder="nom@${o:html(applicationScope.domaineMail)}"
           value="${o:html(login)}">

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