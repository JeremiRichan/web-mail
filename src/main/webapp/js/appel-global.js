// Appels entrants sur toutes les pages (Messagerie, Chat) ; la page /appel a son propre script
"use strict";

(() => {
  document.addEventListener("DOMContentLoaded", async () => {
    const contexte = document.querySelector('meta[name="contexte"]')?.content ?? "";
    if (window.location.pathname === contexte + "/appel") return;   // appel.js s'en charge
    if (!window.SIP || !document.querySelector('meta[name="csrf"]')) return;

    const fenetre = construireFenetre();
    document.body.appendChild(fenetre.racine);

    const etat = { utilisateurSip: null, enregistre: false, arreterSonnerie: null, extensionAppelant: null };

    // ----- Construction de la fenetre (createElement : pas d'innerHTML) -----

    function construireFenetre() {
      const racine = Commun.element("div", "fenetre-fond masque appel-global");
      const boite = Commun.element("div", "fenetre");
      boite.setAttribute("role", "dialog");
      boite.setAttribute("aria-modal", "true");
      boite.setAttribute("aria-labelledby", "titreAppelGlobal");

      const titre = Commun.element("h2", null, "Appel entrant");
      titre.id = "titreAppelGlobal";
      const texte = Commun.element("p");

      const videos = Commun.element("div", "appel-global-videos masque");
      const videoDistante = document.createElement("video");
      videoDistante.autoplay = true;
      videoDistante.playsInline = true;
      const videoLocale = document.createElement("video");
      videoLocale.autoplay = true;
      videoLocale.playsInline = true;
      videoLocale.muted = true;
      videos.append(videoDistante, videoLocale);

      const actions = Commun.element("div", "actions");
      const boutonRefuser = bouton("bouton danger", "Refuser");
      const boutonAccepter = bouton("bouton", "Accepter");
      const boutonRaccrocher = bouton("bouton danger masque", "Raccrocher");
      actions.append(boutonRefuser, boutonAccepter, boutonRaccrocher);

      boite.append(titre, texte, videos, actions);
      racine.appendChild(boite);
      return { racine, titre, texte, videos, videoLocale, videoDistante, boutonRefuser, boutonAccepter, boutonRaccrocher };
    }

    function bouton(classe, libelle) {
      const noeud = Commun.element("button", classe, libelle);
      noeud.type = "button";
      return noeud;
    }

    // ----- Etats de la fenetre : "sonne", "en communication", fermee -----

    function afficherSonnerie(nomAppelant) {
      fenetre.titre.textContent = "Appel entrant";
      fenetre.texte.textContent = nomAppelant + " vous appelle.";
      basculer({ videos: false, accepter: true, refuser: true, raccrocher: false });
      fenetre.racine.classList.remove("masque");
      arreterSonnerie();
      etat.arreterSonnerie = Commun.demarrerSonnerie();
    }

    function afficherCommunication() {
      arreterSonnerie();
      fenetre.titre.textContent = "En communication";
      basculer({ videos: true, accepter: false, refuser: false, raccrocher: true });
    }

    function fermer() {
      arreterSonnerie();
      fenetre.racine.classList.add("masque");
      fenetre.videoLocale.srcObject = null;
      fenetre.videoDistante.srcObject = null;
    }

    function basculer(visibles) {
      fenetre.videos.classList.toggle("masque", !visibles.videos);
      fenetre.boutonAccepter.classList.toggle("masque", !visibles.accepter);
      fenetre.boutonRefuser.classList.toggle("masque", !visibles.refuser);
      fenetre.boutonRaccrocher.classList.toggle("masque", !visibles.raccrocher);
    }

    function arreterSonnerie() {
      if (etat.arreterSonnerie) etat.arreterSonnerie();
      etat.arreterSonnerie = null;
    }

    function erreurDiscrete(erreur) {
      console.error("Appel global :", erreur && erreur.message ? erreur.message : erreur);
    }

    // ----- Boutons -----

    fenetre.boutonAccepter.addEventListener("click", async () => {
      try {
        await etat.utilisateurSip.answer();
        afficherCommunication();
      } catch (erreur) {
        erreurDiscrete(erreur);
        fermer();
      }
    });

    fenetre.boutonRefuser.addEventListener("click", async () => {
      const extension = etat.extensionAppelant;
      fermer();
      try {
        await etat.utilisateurSip.decline();
        if (extension) {
          await Commun.envoyerFormulaire("/api/appel/refuser", { extension }).catch(() => {});
        }
      } catch (erreur) {
        erreurDiscrete(erreur);
      }
    });

    fenetre.boutonRaccrocher.addEventListener("click", async () => {
      try {
        await etat.utilisateurSip.hangup();
      } catch (erreur) {
        erreurDiscrete(erreur);
        fermer();
      }
    });

    // ----- Enregistrement SIP de la page courante -----

    async function demarrer() {
      let identifiants;
      try {
        identifiants = await Commun.api("/api/appel/identifiants");
      } catch (erreur) {
        erreurDiscrete(erreur);
        return;
      }

      etat.utilisateurSip = Commun.creerUtilisateurSip(identifiants, fenetre.videoLocale, fenetre.videoDistante, {
        onRegistered: () => { etat.enregistre = true; },
        onUnregistered: () => { etat.enregistre = false; },
        onServerDisconnect: () => { etat.enregistre = false; },
        onCallReceived: () => {
          const appelant = Commun.identiteAppelant(etat.utilisateurSip);
          etat.extensionAppelant = appelant.extension;
          afficherSonnerie(appelant.nom);
        },
        onCallAnswered: afficherCommunication,
        onCallHangup: fermer,
      });

      try {
        await etat.utilisateurSip.connect();
        await etat.utilisateurSip.register();
      } catch (erreur) {
        erreurDiscrete(erreur);
      }
    }

    // En quittant la page, on se desenregistre : Asterisk n'appellera pas un onglet ferme
    window.addEventListener("pagehide", () => {
      if (etat.utilisateurSip && etat.enregistre) {
        etat.utilisateurSip.unregister().catch(() => {});
      }
    });

    await demarrer();
  });
})();
