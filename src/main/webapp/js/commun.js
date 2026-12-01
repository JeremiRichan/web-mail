// Outils partages par toutes les pages
"use strict";

const Commun = (() => {
  const contexte = document.querySelector('meta[name="contexte"]')?.content ?? "";
  const jetonCsrf = document.querySelector('meta[name="csrf"]')?.content ?? "";

  async function api(chemin, options = {}) {
    const entetes = Object.assign({ "X-CSRF-Jeton": jetonCsrf }, options.headers ?? {});
    const reponse = await fetch(contexte + chemin, Object.assign({}, options, {
      headers: entetes,
      credentials: "same-origin",
    }));

    if (reponse.status === 401) {
      window.location.href = contexte + "/connexion";
      throw new Error("Session expirée");
    }
    const donnees = await reponse.json().catch(() => ({}));
    if (!reponse.ok) {
      throw new Error(donnees.erreur ?? "Erreur " + reponse.status);
    }
    return donnees;
  }

  function envoyerFormulaire(chemin, valeurs) {
    return api(chemin, { method: "POST", body: new URLSearchParams(valeurs) });
  }

  // Cree un element avec du texte : jamais d'innerHTML avec des donnees recues
  function element(balise, classe, texte) {
    const noeud = document.createElement(balise);
    if (classe) noeud.className = classe;
    if (texte !== undefined && texte !== null) noeud.textContent = texte;
    return noeud;
  }

  function vider(noeud) {
    while (noeud.firstChild) noeud.removeChild(noeud.firstChild);
  }

  function formaterDate(dateIso) {
    if (!dateIso) return "";
    const date = new Date(dateIso);
    const aujourdHui = new Date();
    const memeJour = date.toDateString() === aujourdHui.toDateString();
    return memeJour
      ? date.toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" })
      : date.toLocaleDateString("fr-FR", { day: "2-digit", month: "2-digit", year: "numeric" })
        + " " + date.toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" });
  }

  function formaterTaille(octets) {
    if (octets < 1024) return octets + " o";
    if (octets < 1024 * 1024) return Math.round(octets / 1024) + " Ko";
    return (octets / (1024 * 1024)).toFixed(1) + " Mo";
  }

  return { contexte, jetonCsrf, api, envoyerFormulaire, element, vider, formaterDate, formaterTaille };
})();
