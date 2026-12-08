// Webmail : dossiers, liste, lecture, redaction
"use strict";

(() => {
  const NOMS_DOSSIERS = { INBOX: "Boîte de réception", Sent: "Envoyés", Drafts: "Brouillons", Trash: "Corbeille" };

  const etat = { dossier: "INBOX", page: 1, total: 0, taillePage: 25, messageOuvert: null };

  const listeDossiers = document.getElementById("listeDossiers");
  const listeMessages = document.getElementById("listeMessages");
  const infoPage = document.getElementById("infoPage");
  const pagePrecedente = document.getElementById("pagePrecedente");
  const pageSuivante = document.getElementById("pageSuivante");
  const messageVide = document.getElementById("messageVide");
  const lecture = document.getElementById("lecture");
  const fenetreRedaction = document.getElementById("fenetreRedaction");
  const formulaireRedaction = document.getElementById("formulaireRedaction");
  const erreurRedaction = document.getElementById("erreurRedaction");
  const boutonEnvoyer = document.getElementById("boutonEnvoyer");

  // ----- Dossiers et liste des messages -----

  async function chargerDossiers() {
    try {
      const { dossiers } = await Commun.api("/api/mail/dossiers");
      Commun.vider(listeDossiers);
      for (const dossier of dossiers) {
        const ligne = Commun.element("div", "dossier" + (dossier.nom === etat.dossier ? " selection" : ""));
        ligne.appendChild(Commun.element("span", null, NOMS_DOSSIERS[dossier.nom] ?? dossier.nom));
        if (dossier.nonLus > 0) {
          ligne.appendChild(Commun.element("span", "pastille", dossier.nonLus));
        }
        ligne.addEventListener("click", () => {
          etat.dossier = dossier.nom;
          etat.page = 1;
          chargerDossiers();
          chargerMessages();
          fermerLecture();
        });
        listeDossiers.appendChild(ligne);
      }
    } catch (erreur) {
      Commun.vider(listeDossiers);
      listeDossiers.appendChild(Commun.element("p", "erreur", erreur.message));
    }
  }

  async function chargerMessages() {
    Commun.vider(listeMessages);
    try {
      const resultat = await Commun.api(
        "/api/mail/messages?dossier=" + encodeURIComponent(etat.dossier) + "&page=" + etat.page);
      etat.total = resultat.total;

      if (resultat.messages.length === 0) {
        listeMessages.appendChild(Commun.element("li", "discret", "Aucun message."));
      }
      for (const message of resultat.messages) {
        listeMessages.appendChild(ligneMessage(message));
      }

      const nombrePages = Math.max(1, Math.ceil(etat.total / etat.taillePage));
      infoPage.textContent = "Page " + etat.page + " / " + nombrePages;
      pagePrecedente.disabled = etat.page <= 1;
      pageSuivante.disabled = etat.page >= nombrePages;
    } catch (erreur) {
      listeMessages.appendChild(Commun.element("li", "erreur", erreur.message));
    }
  }

  function ligneMessage(message) {
    const ligne = Commun.element("li", message.lu ? "" : "non-lu");
    const correspondant = etat.dossier === "Sent" ? "À : " + message.destinataires : message.expediteur;
    ligne.appendChild(Commun.element("div", "discret", correspondant));
    ligne.appendChild(Commun.element("div", "sujet", (message.piecesJointes ? "📎 " : "") + message.sujet));
    ligne.appendChild(Commun.element("div", "discret", Commun.formaterDate(message.date)));
    ligne.addEventListener("click", () => {
      document.querySelectorAll("#listeMessages li").forEach((autre) => autre.classList.remove("selection"));
      ligne.classList.add("selection");
      ligne.classList.remove("non-lu");
      ouvrirMessage(message.uid);
    });
    return ligne;
  }

  // ----- Lecture d'un message -----

  async function ouvrirMessage(uid) {
    try {
      const message = await Commun.api(
        "/api/mail/message?dossier=" + encodeURIComponent(etat.dossier) + "&uid=" + uid);
      etat.messageOuvert = message;

      document.getElementById("lectureSujet").textContent = message.sujet;
      document.getElementById("lectureExpediteur").textContent = message.expediteur;
      document.getElementById("lectureDestinataires").textContent = message.destinataires;
      document.getElementById("lectureCopie").textContent = message.copie;
      document.getElementById("ligneCopie").classList.toggle("masque", !message.copie);
      document.getElementById("lectureDate").textContent = Commun.formaterDate(message.date);
      document.getElementById("lectureCorps").textContent = message.corps;

      const zonePieces = document.getElementById("lecturePieces");
      Commun.vider(zonePieces);
      for (const piece of message.pieces) {
        const lien = Commun.element("a", null, piece.nom + " (" + Commun.formaterTaille(piece.taille) + ")");
        lien.href = Commun.contexte + "/api/mail/piece?dossier=" + encodeURIComponent(etat.dossier)
          + "&uid=" + message.uid + "&numero=" + piece.numero;
        zonePieces.appendChild(lien);
      }

      messageVide.classList.add("masque");
      lecture.classList.remove("masque");
      chargerDossiers();
    } catch (erreur) {
      alert(erreur.message);
    }
  }

  function fermerLecture() {
    etat.messageOuvert = null;
    lecture.classList.add("masque");
    messageVide.classList.remove("masque");
  }

  // ----- Fenetre de redaction -----

  // valeurs : { titre, destinataires, sujet, corps } pour Repondre / Transferer
  function ouvrirRedaction(valeurs = {}) {
    formulaireRedaction.reset();
    erreurRedaction.classList.add("masque");
    document.getElementById("titreRedaction").textContent = valeurs.titre ?? "Nouveau message";
    document.getElementById("champDestinataires").value = valeurs.destinataires ?? "";
    document.getElementById("champSujet").value = valeurs.sujet ?? "";
    document.getElementById("champCorps").value = valeurs.corps ?? "";
    fenetreRedaction.classList.remove("masque");
    document.getElementById(valeurs.destinataires ? "champCorps" : "champDestinataires").focus();
  }

  function fermerRedaction() {
    fenetreRedaction.classList.add("masque");
  }

  function afficherErreurRedaction(message) {
    erreurRedaction.textContent = message;
    erreurRedaction.classList.remove("masque");
  }

  // Corps d'une reponse : le message d'origine prefixe par "> "
  function citation(message) {
    const lignes = message.corps.split("\n").map((ligne) => "> " + ligne).join("\n");
    return "\n\nLe " + Commun.formaterDate(message.date) + ", " + message.expediteur + " a écrit :\n" + lignes;
  }

  // "Jean Dupont <jean@x.org>" -> "jean@x.org"
  function adresseSeule(texte) {
    const correspondance = /<([^>]+)>/.exec(texte);
    return correspondance ? correspondance[1] : texte;
  }

  // ----- Envoi -----
  formulaireRedaction.addEventListener("submit", async (evenement) => {
    evenement.preventDefault();
    if (!document.getElementById("champDestinataires").value.trim()) {
      afficherErreurRedaction("Indiquez au moins un destinataire.");
      return;
    }
    boutonEnvoyer.disabled = true;
    boutonEnvoyer.textContent = "Envoi…";
    try {
      await Commun.api("/api/mail/envoyer", { method: "POST", body: new FormData(formulaireRedaction) });
      fermerRedaction();
      if (etat.dossier === "Sent") chargerMessages();
      chargerDossiers();
    } catch (erreur) {
      afficherErreurRedaction(erreur.message);
    } finally {
      boutonEnvoyer.disabled = false;
      boutonEnvoyer.textContent = "Envoyer";
    }
  });

  // "Annuler" ferme sans rien enregistrer ; "Enregistrer le brouillon" range le message dans Drafts
  document.getElementById("boutonNouveau").addEventListener("click", () => ouvrirRedaction());
  document.getElementById("boutonAnnuler").addEventListener("click", fermerRedaction);

  const boutonBrouillon = document.getElementById("boutonBrouillon");
  boutonBrouillon.addEventListener("click", async () => {
    boutonBrouillon.disabled = true;
    try {
      await Commun.api("/api/mail/brouillon", { method: "POST", body: new FormData(formulaireRedaction) });
      fermerRedaction();
      chargerDossiers();
      if (etat.dossier === "Drafts") chargerMessages();
    } catch (erreur) {
      afficherErreurRedaction(erreur.message);
    } finally {
      boutonBrouillon.disabled = false;
    }
  });

  document.getElementById("boutonRepondre").addEventListener("click", () => {
    const message = etat.messageOuvert;
    if (!message) return;
    ouvrirRedaction({
      titre: "Répondre",
      destinataires: adresseSeule(message.expediteur),
      sujet: message.sujet.startsWith("Re:") ? message.sujet : "Re: " + message.sujet,
      corps: citation(message),
    });
  });

  document.getElementById("boutonTransferer").addEventListener("click", () => {
    const message = etat.messageOuvert;
    if (!message) return;
    ouvrirRedaction({
      titre: "Transférer",
      sujet: "Tr: " + message.sujet,
      corps: "\n\n---------- Message transféré ----------\nDe : " + message.expediteur
        + "\nSujet : " + message.sujet + "\n\n" + message.corps,
    });
  });

  document.getElementById("boutonSupprimer").addEventListener("click", async () => {
    const message = etat.messageOuvert;
    if (!message) return;
    const definitif = etat.dossier === "Trash";
    if (!confirm(definitif ? "Supprimer définitivement ce message ?" : "Déplacer ce message dans la corbeille ?")) return;
    try {
      await Commun.envoyerFormulaire("/api/mail/supprimer", { dossier: etat.dossier, uid: message.uid });
      fermerLecture();
      chargerMessages();
      chargerDossiers();
    } catch (erreur) {
      alert(erreur.message);
    }
  });

  // ----- Pagination, fermeture, rafraichissement -----

  pagePrecedente.addEventListener("click", () => { etat.page -= 1; chargerMessages(); });
  pageSuivante.addEventListener("click", () => { etat.page += 1; chargerMessages(); });

  fenetreRedaction.addEventListener("click", (evenement) => {
    if (evenement.target === fenetreRedaction) fermerRedaction();
  });
  document.addEventListener("keydown", (evenement) => {
    if (evenement.key === "Escape") fermerRedaction();
  });

  chargerDossiers();
  chargerMessages();
  setInterval(() => { chargerDossiers(); if (etat.page === 1) chargerMessages(); }, 60000);
})();
