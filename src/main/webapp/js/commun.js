// Outils partages par toutes les pages
"use strict";

const Commun = (() => {
  const contexte = document.querySelector('meta[name="contexte"]')?.content ?? "";
  const jetonCsrf = document.querySelector('meta[name="csrf"]')?.content ?? "";

  // ----- Appels a l'API JSON du serveur -----

  // fetch + jeton CSRF ; renvoie le JSON, ou leve une Error avec le message du serveur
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

  // Envoi fiable pendant la fermeture de la page (fetch serait interrompu)
  function envoyerEnQuittant(chemin, valeurs) {
    const corps = new URLSearchParams(Object.assign({ csrf: jetonCsrf }, valeurs));
    navigator.sendBeacon(contexte + chemin, corps);
  }

  // ----- Construction du DOM -----

  // Cree un element avec du texte : jamais d'innerHTML avec des donnees recues (XSS)
  function element(balise, classe, texte) {
    const noeud = document.createElement(balise);
    if (classe) noeud.className = classe;
    if (texte !== undefined && texte !== null) noeud.textContent = texte;
    return noeud;
  }

  function vider(noeud) {
    while (noeud.firstChild) noeud.removeChild(noeud.firstChild);
  }

  // ----- Formats d'affichage -----

  // Heure seule pour aujourd'hui, sinon date + heure
  function formaterDate(dateIso) {
    if (!dateIso) return "";
    const date = new Date(dateIso);
    const heure = date.toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" });
    if (date.toDateString() === new Date().toDateString()) return heure;
    return date.toLocaleDateString("fr-FR", { day: "2-digit", month: "2-digit", year: "numeric" }) + " " + heure;
  }

  function formaterTaille(octets) {
    if (octets < 1024) return octets + " o";
    if (octets < 1024 * 1024) return Math.round(octets / 1024) + " Ko";
    return (octets / (1024 * 1024)).toFixed(1) + " Mo";
  }

  // ----- Appels video (utilise par appel.js et appel-global.js) -----

  // Bip de 0,8 s toutes les 2 s, synthetise (aucun fichier audio). Renvoie la fonction d'arret.
  function demarrerSonnerie() {
    const contexteAudio = new (window.AudioContext || window.webkitAudioContext)();
    const bip = () => {
      const oscillateur = contexteAudio.createOscillator();
      const volume = contexteAudio.createGain();
      oscillateur.frequency.value = 440;
      volume.gain.value = 0.1;
      oscillateur.connect(volume).connect(contexteAudio.destination);
      oscillateur.start();
      oscillateur.stop(contexteAudio.currentTime + 0.8);
    };
    bip();
    const intervalle = setInterval(bip, 2000);
    return () => {
      clearInterval(intervalle);
      contexteAudio.close();
    };
  }

  // Client SIP.js connecte a Asterisk (WSS) avec les identifiants donnes par /api/appel/identifiants
  function creerUtilisateurSip(identifiants, videoLocale, videoDistante, delegue) {
    return new SIP.Web.SimpleUser(identifiants.serveurWss, {
      aor: "sip:" + identifiants.extension + "@" + identifiants.domaine,
      media: {
        constraints: { audio: true, video: true },
        local: { video: videoLocale },
        remote: { video: videoDistante },
      },
      userAgentOptions: {
        authorizationUsername: identifiants.extension,
        authorizationPassword: identifiants.motDePasse,
        displayName: identifiants.nom,
      },
      reconnectionAttempts: 10,
      reconnectionDelay: 5,
      delegate: delegue,
    });
  }

  // Nom et extension de l'appelant d'un appel entrant
  function identiteAppelant(utilisateurSip) {
    const identite = utilisateurSip.session ? utilisateurSip.session.remoteIdentity : null;
    return {
      nom: identite ? (identite.displayName || identite.uri.user) : "Un utilisateur",
      extension: identite ? identite.uri.user : null,
    };
  }

  return {
    contexte, jetonCsrf,
    api, envoyerFormulaire, envoyerEnQuittant,
    element, vider,
    formaterDate, formaterTaille,
    demarrerSonnerie, creerUtilisateurSip, identiteAppelant,
  };
})();
