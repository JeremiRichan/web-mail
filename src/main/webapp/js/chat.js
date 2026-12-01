// Chat temps reel par WebSocket
"use strict";

(() => {
  const monId = Number(document.querySelector('meta[name="utilisateur-id"]').content);

  const etat = {
    conversationOuverte: null,
    nomCorrespondant: "",
    plusAncienId: 0,
    historiqueComplet: false,
    contacts: [],
    conversations: [],
    socket: null,
    delaiReconnexion: 1000,
    dernierSignalEcriture: 0,
  };

  const listeConversations = document.getElementById("listeConversations");
  const listeContacts = document.getElementById("listeContacts");
  const enteteConversation = document.getElementById("enteteConversation");
  const filMessages = document.getElementById("filMessages");
  const indicateurEcriture = document.getElementById("indicateurEcriture");
  const formulaireMessage = document.getElementById("formulaireMessage");
  const champMessage = document.getElementById("champMessage");
  const boutonEnvoyerMessage = document.getElementById("boutonEnvoyerMessage");

  let minuteurEcriture = null;

  // ----- Connexion WebSocket (reconnexion automatique) -----
  function connecter() {
    const protocole = window.location.protocol === "https:" ? "wss://" : "ws://";
    const socket = new WebSocket(protocole + window.location.host + Commun.contexte + "/ws/chat");
    etat.socket = socket;

    socket.addEventListener("open", () => {
      etat.delaiReconnexion = 1000;
      chargerConversations();
      chargerContacts();
    });
    socket.addEventListener("message", (evenement) => traiterEvenement(JSON.parse(evenement.data)));
    socket.addEventListener("close", () => {
      setTimeout(connecter, etat.delaiReconnexion);
      etat.delaiReconnexion = Math.min(etat.delaiReconnexion * 2, 30000);
    });
  }

  function envoyerSurSocket(donnees) {
    if (etat.socket && etat.socket.readyState === WebSocket.OPEN) {
      etat.socket.send(JSON.stringify(donnees));
      return true;
    }
    return false;
  }

  function traiterEvenement(evenement) {
    switch (evenement.type) {
      case "message":
        if (evenement.conversationId === etat.conversationOuverte) {
          ajouterBulle(evenement, true);
          if (evenement.expediteurId !== monId) {
            envoyerSurSocket({ type: "lu", conversationId: etat.conversationOuverte });
            indicateurEcriture.textContent = "";
          }
        }
        chargerConversations();
        break;
      case "ecrit":
        if (evenement.conversationId === etat.conversationOuverte) {
          indicateurEcriture.textContent = etat.nomCorrespondant + " écrit…";
          clearTimeout(minuteurEcriture);
          minuteurEcriture = setTimeout(() => { indicateurEcriture.textContent = ""; }, 3000);
        }
        break;
      case "presence":
        mettreAJourPresence(evenement.utilisateurId, evenement.enLigne);
        break;
      case "erreur":
        alert(evenement.message);
        break;
      default:
        break;
    }
  }

  // ----- Listes -----
  async function chargerConversations() {
    try {
      const { conversations } = await Commun.api("/api/chat/conversations");
      etat.conversations = conversations;
      Commun.vider(listeConversations);
      if (conversations.length === 0) {
        listeConversations.appendChild(Commun.element("li", "discret", "Aucune conversation."));
      }
      for (const conversation of conversations) {
        const ligne = Commun.element("li", conversation.id === etat.conversationOuverte ? "selection" : "");
        ligne.dataset.utilisateur = conversation.correspondantId;
        ligne.appendChild(Commun.element("span", "point-presence" + (conversation.enLigne ? " en-ligne" : "")));
        ligne.appendChild(Commun.element("span", null, conversation.correspondantNom));
        if (conversation.nonLus > 0 && conversation.id !== etat.conversationOuverte) {
          ligne.appendChild(document.createTextNode(" "));
          ligne.appendChild(Commun.element("span", "pastille", conversation.nonLus));
        }
        ligne.addEventListener("click", () => ouvrirConversation(conversation.id, conversation.correspondantNom));
        listeConversations.appendChild(ligne);
      }
    } catch (erreur) {
      Commun.vider(listeConversations);
      listeConversations.appendChild(Commun.element("li", "erreur", erreur.message));
    }
  }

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
        ligne.dataset.utilisateur = contact.id;
        ligne.appendChild(Commun.element("span", "point-presence" + (contact.enLigne ? " en-ligne" : "")));
        ligne.appendChild(Commun.element("span", null, contact.nom));
        ligne.addEventListener("click", () => demarrerAvec(contact));
        listeContacts.appendChild(ligne);
      }
    } catch (erreur) {
      Commun.vider(listeContacts);
      listeContacts.appendChild(Commun.element("li", "erreur", erreur.message));
    }
  }

  function mettreAJourPresence(utilisateurId, enLigne) {
    document.querySelectorAll('li[data-utilisateur="' + utilisateurId + '"] .point-presence')
      .forEach((point) => point.classList.toggle("en-ligne", enLigne));
  }

  async function demarrerAvec(contact) {
    try {
      const { conversationId } = await Commun.envoyerFormulaire("/api/chat/ouvrir", { correspondantId: contact.id });
      await ouvrirConversation(conversationId, contact.nom);
      chargerConversations();
    } catch (erreur) {
      alert(erreur.message);
    }
  }

  // ----- Conversation -----
  async function ouvrirConversation(conversationId, nomCorrespondant) {
    etat.conversationOuverte = conversationId;
    etat.nomCorrespondant = nomCorrespondant;
    etat.plusAncienId = 0;
    etat.historiqueComplet = false;
    enteteConversation.textContent = nomCorrespondant;
    indicateurEcriture.textContent = "";
    Commun.vider(filMessages);
    champMessage.disabled = false;
    boutonEnvoyerMessage.disabled = false;
    champMessage.focus();

    await chargerHistorique(false);
    envoyerSurSocket({ type: "lu", conversationId });
    chargerConversations();
  }

  async function chargerHistorique(plusAnciens) {
    const conversationId = etat.conversationOuverte;
    const parametres = "conversationId=" + conversationId + (plusAnciens ? "&avant=" + etat.plusAncienId : "");
    try {
      const { messages } = await Commun.api("/api/chat/messages?" + parametres);
      if (conversationId !== etat.conversationOuverte) return;

      const hauteurAvant = filMessages.scrollHeight;
      const premierNoeud = filMessages.firstChild;
      for (const message of messages) {
        const bulle = creerBulle(message);
        if (plusAnciens) filMessages.insertBefore(bulle, premierNoeud);
        else filMessages.appendChild(bulle);
      }
      if (messages.length > 0) etat.plusAncienId = messages[0].id;
      if (messages.length < 50) etat.historiqueComplet = true;

      if (plusAnciens) filMessages.scrollTop = filMessages.scrollHeight - hauteurAvant;
      else filMessages.scrollTop = filMessages.scrollHeight;
    } catch (erreur) {
      filMessages.appendChild(Commun.element("p", "erreur", erreur.message));
    }
  }

  function creerBulle(message) {
    const bulle = Commun.element("div", "bulle" + (message.expediteurId === monId ? " moi" : ""), message.contenu);
    bulle.appendChild(Commun.element("span", "heure", Commun.formaterDate(message.dateEnvoi)));
    return bulle;
  }

  function ajouterBulle(message, defiler) {
    filMessages.appendChild(creerBulle(message));
    if (defiler) filMessages.scrollTop = filMessages.scrollHeight;
  }

  formulaireMessage.addEventListener("submit", (evenement) => {
    evenement.preventDefault();
    const contenu = champMessage.value.trim();
    if (!contenu || !etat.conversationOuverte) return;
    if (envoyerSurSocket({ type: "envoyer", conversationId: etat.conversationOuverte, contenu })) {
      champMessage.value = "";
    } else {
      alert("Connexion au chat perdue, nouvelle tentative en cours…");
    }
  });

  champMessage.addEventListener("keydown", (evenement) => {
    if (evenement.key === "Enter" && !evenement.shiftKey) {
      evenement.preventDefault();
      formulaireMessage.requestSubmit();
    }
  });

  champMessage.addEventListener("input", () => {
    const maintenant = Date.now();
    if (etat.conversationOuverte && maintenant - etat.dernierSignalEcriture > 2000) {
      etat.dernierSignalEcriture = maintenant;
      envoyerSurSocket({ type: "ecrit", conversationId: etat.conversationOuverte });
    }
  });

  filMessages.addEventListener("scroll", () => {
    if (filMessages.scrollTop === 0 && etat.conversationOuverte && !etat.historiqueComplet) {
      chargerHistorique(true);
    }
  });

  connecter();
})();
