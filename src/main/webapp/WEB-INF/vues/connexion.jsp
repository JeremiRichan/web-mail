<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="o" uri="/outils" %>
<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Connexion · Mailly</title>
  <link rel="icon" href="data:,">
  <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css">
</head>
<body>
<main class="carte">
  <h1>Connexion</h1>
  <p class="discret">Messagerie, chat et appels vidéo</p>

  <p class="succes ${param.inscrit == '1' ? '' : 'masque'}" role="status">Compte créé. Vous pouvez vous connecter.</p>
  <p class="erreur ${empty erreur ? 'masque' : ''}" role="alert">${o:html(erreur)}</p>

  <form method="post" action="${pageContext.request.contextPath}/connexion">
    <input type="hidden" name="csrf" value="${o:html(sessionScope.csrfJeton)}">

    <label for="login">Adresse (identifiant@domaine)</label>
    <input id="login" name="login" type="text" required maxlength="320" autocomplete="username"
           pattern="[^\s@]+@[^\s@]+"
           title="Le login doit contenir '@' (ex. nom@domaine)"
           value="${o:html(login)}">

    <label for="motDePasse">Mot de passe</label>
    <input id="motDePasse" name="motDePasse" type="password" required maxlength="128" autocomplete="current-password">

    <button type="submit" class="bouton">Se connecter</button>
  </form>

  <p class="discret">Pas encore de compte ? <a href="${pageContext.request.contextPath}/inscription">Créer un compte</a></p>
</main>
</body>
</html>