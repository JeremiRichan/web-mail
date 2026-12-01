// Appels audio et video WebRTC via Asterisk (SIP sur WebSocket securise)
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
    appelEnCours: null,
    contacts: [],
    sonnerie: null,
  };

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

  // ----- Sonnerie synthetisee (aucun fichier audio) -----
  function demarrerSonnerie() {
    arreterSonnerie();
    const contexteAudio = new (window.AudioContext || window.webkitAudioContext)();
    const intervalle = setInterval(() => {
      const oscillateur = contexteAudio.createOscillator();
      const volume = contexteAudio.createGain();
      oscillateur.frequency.value = 440;
      volume.gain.value = 0.1;
      oscillateur.connect(volume).connect(contexteAudio.destination);
      oscillateur.start();
      oscillateur.stop(contexteAudio.currentTime + 0.8);
    }, 2000);
    etat.sonnerie = { contexteAudio, intervalle };
  }

  function arreterSonnerie() {
    if (!etat.sonnerie) return;
    clearInterval(etat.sonnerie.intervalle);
    etat.sonnerie.contexteAudio.close();
    etat.sonnerie = null;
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

    const identifiants = etat.identifiants;
    etat.utilisateurSip = new SIP.Web.SimpleUser(identifiants.serveurWss, {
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
      delegate: {
        onRegistered: () => { etat.enregistre = true; afficherStatut("Prêt à appeler."); },
        onUnregistered: () => { etat.enregistre = false; },
        onServerDisconnect: () => {
          etat.enregistre = false;
          afficherStatut("Serveur d'appels injoignable, nouvelle tentative…");
        },
        onCallReceived: appelRecu,
        onCallAnswered: appelDecroche,
        onCallHangup: appelTermine,
      },
    });

    try {
      await etat.utilisateurSip.connect();
      await etat.utilisateurSip.register();
    } catch (erreur) {
      const detail = erreur && erreur.message ? erreur.message : "erreur inconnue";
      afficherStatut("Connexion WSS à Asterisk impossible (" + detail + "). Vérifiez le certificat TLS, le port 8089 et le service Asterisk.");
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
      const { appelId, extension } = await Commun.envoyerFormulaire("/api/appel/commencer", { appeleId: contact.id });
      etat.appelEnCours = { id: appelId, sortant: true, decroche: false };
      afficherStatut("Appel de " + contact.nom + "…");
      afficherCommandesAppel(true);
      await etat.utilisateurSip.call("sip:" + extension + "@" + etat.identifiants.domaine);
    } catch (erreur) {
      afficherStatut(messageErreurMedia(erreur));
      await terminerJournal("MANQUE");
      afficherCommandesAppel(false);
    }
  }

  // ----- Appel entrant -----
  function appelRecu() {
    const identite = etat.utilisateurSip.session ? etat.utilisateurSip.session.remoteIdentity : null;
    const nomAppelant = identite ? (identite.displayName || identite.uri.user) : "Un utilisateur";
    texteAppelEntrant.textContent = nomAppelant + " vous appelle.";
    fenetreAppelEntrant.classList.remove("masque");
    etat.appelEnCours = { id: null, sortant: false, decroche: false };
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
    try {
      await etat.utilisateurSip.decline();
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
    const appel = etat.appelEnCours;
    if (appel && appel.sortant) {
      await terminerJournal(appel.decroche ? "TERMINE" : "MANQUE");
    }
    etat.appelEnCours = null;
    afficherStatut(etat.enregistre ? "Appel terminé. Prêt à appeler." : "Appel terminé.");
    chargerHistorique();
  }

  async function terminerJournal(statut) {
    const appel = etat.appelEnCours;
    if (!appel || !appel.id) return;
    try {
      await Commun.envoyerFormulaire("/api/appel/terminer", { appelId: appel.id, statut });
    } catch (erreur) {
      // Le journal peut deja avoir ete clos par l'autre participant
    }
    appel.id = null;
  }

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
      etat.contacts = contacts;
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

  window.addEventListener("beforeunload", () => {
    if (etat.utilisateurSip && etat.enregistre) {
      etat.utilisateurSip.unregister().catch(() => {});
    }
  });

  chargerContacts();
  chargerHistorique();
  setInterval(chargerContacts, 30000);
  demarrer();
})();
