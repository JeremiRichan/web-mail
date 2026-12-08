<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" isErrorPage="true" %>
<%@ taglib prefix="o" uri="/outils" %>
<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Erreur · Mailly</title>
  <link rel="icon" href="data:,">
  <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css">
</head>
<body>
<main class="carte">
  <h1>Page indisponible</h1>
  <p>La page demandée est introuvable, interdite ou le serveur a rencontré un problème.</p>
  <p class="discret">
    Code : ${pageContext.errorData.statusCode}
    — requête : ${o:html(requestScope['jakarta.servlet.error.request_uri'])}
  </p>
  <p>
    <a href="${pageContext.request.contextPath}/connexion">Retour à la connexion</a>
    · <a href="${pageContext.request.contextPath}/mail">Retour à la messagerie</a>
  </p>
</main>
</body>
</html>
