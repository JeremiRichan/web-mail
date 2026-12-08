// Page "Appels video" : WebRTC via Asterisk (SIP sur WebSocket securise)
"use strict";

(() => {
  const statutAppel = document.getElementById("statutAppel");
  const videoLocale = document.getElementById("videoLocale");
  const videoDistante = document.getElementById("videoDistante");
  const boutonRaccrocher = document.getElementById("boutonRaccrocher");
  const boutonMicro = document.getElementById("boutonMicro");
  const boutonCamera = document.getElementById("boutonCamera");
  const fenetreAppelEntrant = document.getElementById("fenetreAppelEntrant");
  const texteAppelEntrant = document.getElementById("texteAppelEntrant");
  const listeContacts = document.getElementById("listeContactsAppel");
  const historiqueAppels = document.getElementById("historiqueAppels");

  const NOMS_STATUTS = { EN_COURS: "en cours", TERMINE: "terminé", MANQUE: "manqué", REFUSE: "refusé" };

  const etat = {
    identifiants: null,
    utilisateurSip: null,
    enregistre: false,
    // { id: id du journal (appels sortants seulement), sortant, decroche, extensionAppelant }
    appelEnCours: null,
    arreterSonnerie: null,
  };

  // ----- Affichage -----

  function afficherStatut(texte) {
    statutAppel.textContent = texte;
  }

  function afficherCommandesAppel(visibles) {
    [boutonRaccrocher, boutonMicro, boutonCamera].forEach((bouton) => bouton.classList.toggle("masque", !visibles));
    boutonMicro.textContent = "Couper le micro";
    boutonCamera.textContent = "Couper la caméra";
  }

  function messageErreurMedia(erreur) {
    const nom = erreur && erreur.name ? erreur.name : "";
    if (nom === "NotAllowedError") return "Accès à la caméra ou au micro refusé : autorisez-le dans le navigateur.";
    if (nom === "NotFoundError") return "Aucune caméra ou aucun micro détecté sur ce poste.";
    if (!window.isSecureContext) return "La page doit être ouverte en HTTPS pour utiliser la caméra.";
    return "Appel impossible : " + (erreur && erreur.message ? erreur.message : "erreur inconnue");
  }

  function demarrerSonnerie() {
    arreterSonnerie();
    etat.arreterSonnerie = Commun.demarrerSonnerie();
  }

  function arreterSonnerie() {
    if (etat.arreterSonnerie) etat.arreterSonnerie();
    etat.arreterSonnerie = null;
  }

  // ----- Connexion a Asterisk -----

  async function demarrer() {
    try {
      etat.identifiants = await Commun.api("/api/appel/identifiants");
    } catch (erreur) {
      afficherStatut(erreur.message);
      return;
    }
    document.getElementById("monExtension").textContent = etat.identifiants.extension;

    etat.utilisateurSip = Commun.creerUtilisateurSip(etat.identifiants, videoLocale, videoDistante, {
      onRegistered: () => { etat.enregistre = true; afficherStatut("Prêt à appeler."); },
      onUnregistered: () => { etat.enregistre = false; },
      onServerDisconnect: () => {
        etat.enregistre = false;
        afficherStatut("Serveur d'appels injoignable, nouvelle tentative…");
      },
      onCallReceived: appelRecu,
      onCallAnswered: appelDecroche,
      onCallHangup: appelTermine,
    });

    try {
      await etat.utilisateurSip.connect();
      await etat.utilisateurSip.register();
    } catch (erreur) {
      const detail = erreur && erreur.message ? erreur.message : "erreur inconnue";
      afficherStatut("Connexion au serveur d'appels impossible (" + detail + "). "
        + "Vérifiez que le port 8089 est ouvert et que le service Asterisk tourne.");
    }
  }

  // ----- Appel sortant -----

  async function appeler(contact) {
    if (!etat.enregistre) {
      afficherStatut("Pas encore connecté au serveur d'appels.");
      return;
    }
    if (etat.appelEnCours) {
      afficherStatut("Un appel est déjà en cours.");
      return;
    }

    try {
      // Le serveur ouvre le journal et renvoie l'extension SIP du correspondant
      const { appelId, extension } = await Commun.envoyerFormulaire("/api/appel/commencer", { appeleId: contact.id });
      etat.appelEnCours = { id: appelId, sortant: true, decroche: false };
      afficherStatut("Appel de " + contact.nom + "…");
      afficherCommandesAppel(true);
      await etat.utilisateurSip.call("sip:" + extension + "@" + etat.identifiants.domaine);
    } catch (erreur) {
      afficherStatut(messageErreurMedia(erreur));
      await terminerJournal("MANQUE");
      etat.appelEnCours = null;
      afficherCommandesAppel(false);
    }
  }

  // ----- Appel entrant -----

  function appelRecu() {
    const appelant = Commun.identiteAppelant(etat.utilisateurSip);
    texteAppelEntrant.textContent = appelant.nom + " vous appelle.";
    fenetreAppelEntrant.classList.remove("masque");
    etat.appelEnCours = { id: null, sortant: false, decroche: false, extensionAppelant: appelant.extension };
    demarrerSonnerie();
  }

  document.getElementById("boutonAccepter").addEventListener("click", async () => {
    fenetreAppelEntrant.classList.add("masque");
    arreterSonnerie();
    try {
      await etat.utilisateurSip.answer();
      afficherCommandesAppel(true);
    } catch (erreur) {
      afficherStatut(messageErreurMedia(erreur));
    }
  });

  document.getElementById("boutonRefuser").addEventListener("click", async () => {
    fenetreAppelEntrant.classList.add("masque");
    arreterSonnerie();
    const extension = etat.appelEnCours ? etat.appelEnCours.extensionAppelant : null;
    try {
      await etat.utilisateurSip.decline();
      if (extension) {
        // L'appele note le refus : l'appelant, lui, ne voit qu'un raccrochage
        await Commun.envoyerFormulaire("/api/appel/refuser", { extension }).catch(() => {});
      }
    } catch (erreur) {
      afficherStatut("Refus impossible : " + erreur.message);
    }
  });

  // ----- Evenements communs -----

  function appelDecroche() {
    if (etat.appelEnCours) etat.appelEnCours.decroche = true;
    afficherStatut("En communication.");
  }

  async function appelTermine() {
    arreterSonnerie();
    fenetreAppelEntrant.classList.add("masque");
    afficherCommandesAppel(false);
    videoLocale.srcObject = null;
    videoDistante.srcObject = null;

    const appel = etat.appelEnCours;
    if (appel && appel.sortant) {
      await terminerJournal(appel.decroche ? "TERMINE" : "MANQUE");
    }
    etat.appelEnCours = null;
    afficherStatut(etat.enregistre ? "Appel terminé. Prêt à appeler." : "Appel terminé.");
    chargerHistorique();
  }

  // Seul l'appelant tient le journal de son appel (il en connait l'id)
  async function terminerJournal(statut) {
    const appel = etat.appelEnCours;
    if (!appel || !appel.id) return;
    try {
      await Commun.envoyerFormulaire("/api/appel/terminer", { appelId: appel.id, statut });
    } catch (erreur) {
      // Deja clos (ex. refuse par l'appele) : rien a faire
    }
    appel.id = null;
  }

  // ----- Boutons pendant l'appel -----

  boutonRaccrocher.addEventListener("click", async () => {
    try {
      await etat.utilisateurSip.hangup();
    } catch (erreur) {
      appelTermine();
    }
  });

  boutonMicro.addEventListener("click", () => {
    const utilisateurSip = etat.utilisateurSip;
    if (utilisateurSip.isMuted()) {
      utilisateurSip.unmute();
      boutonMicro.textContent = "Couper le micro";
    } else {
      utilisateurSip.mute();
      boutonMicro.textContent = "Rétablir le micro";
    }
  });

  boutonCamera.addEventListener("click", () => {
    const flux = etat.utilisateurSip.localMediaStream;
    if (!flux) return;
    const pistesVideo = flux.getVideoTracks();
    const activer = pistesVideo.some((piste) => !piste.enabled);
    pistesVideo.forEach((piste) => { piste.enabled = activer; });
    boutonCamera.textContent = activer ? "Couper la caméra" : "Rétablir la caméra";
  });

  // ----- Listes -----

  async function chargerContacts() {
    try {
      const { contacts } = await Commun.api("/api/contacts");
      Commun.vider(listeContacts);
      if (contacts.length === 0) {
        listeContacts.appendChild(Commun.element("li", "discret", "Aucun autre utilisateur."));
      }
      for (const contact of contacts) {
        const ligne = Commun.element("li");
        ligne.appendChild(Commun.element("span", "point-presence" + (contact.enLigne ? " en-ligne" : "")));
        ligne.appendChild(Commun.element("span", null, contact.nom + " "));

        const bouton = Commun.element("button", "bouton secondaire", "Appeler");
        bouton.type = "button";
        bouton.addEventListener("click", () => appeler(contact));
        ligne.appendChild(bouton);

        listeContacts.appendChild(ligne);
      }
    } catch (erreur) {
      Commun.vider(listeContacts);
      listeContacts.appendChild(Commun.element("li", "erreur", erreur.message));
    }
  }

  async function chargerHistorique() {
    try {
      const { appels } = await Commun.api("/api/appel/historique");
      Commun.vider(historiqueAppels);
      if (appels.length === 0) {
        historiqueAppels.appendChild(Commun.element("li", "discret", "Aucun appel."));
      }
      for (const appel of appels) {
        const ligne = Commun.element("li");
        const sens = appel.sortant ? "↗ " : "↙ ";
        ligne.appendChild(Commun.element("div", null, sens + appel.correspondant));
        ligne.appendChild(Commun.element("div", "discret",
          Commun.formaterDate(appel.debut) + " · " + (NOMS_STATUTS[appel.statut] ?? appel.statut)));
        historiqueAppels.appendChild(ligne);
      }
    } catch (erreur) {
      Commun.vider(historiqueAppels);
      historiqueAppels.appendChild(Commun.element("li", "erreur", erreur.message));
    }
  }

  // ----- Fermeture de la page -----

  window.addEventListener("pagehide", () => {
    const appel = etat.appelEnCours;
    if (appel && appel.sortant && appel.id) {
      Commun.envoyerEnQuittant("/api/appel/terminer", {
        appelId: appel.id,
        statut: appel.decroche ? "TERMINE" : "MANQUE",
      });
    }
    if (etat.utilisateurSip && etat.enregistre) {
      etat.utilisateurSip.unregister().catch(() => {});
    }
  });

  chargerContacts();
  chargerHistorique();
  setInterval(chargerContacts, 30000);
  demarrer();
})();
