package com.projet.mailly.web.api;

import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.service.UtilisateurService;
import com.projet.mailly.util.EcrivainJson;
import com.projet.mailly.web.websocket.ChatEndpoint;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** GET /api/contacts : utilisateurs actifs (sauf soi-meme) et leur presence dans le chat. */
@WebServlet("/api/contacts")
public class ContactsApiServlet extends ApiServlet {

    private static final long serialVersionUID = 1L;

    private final transient UtilisateurService utilisateurService = new UtilisateurService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        Utilisateur connecte = utilisateurConnecte(requete);
        try {
            List<EcrivainJson> contacts = new ArrayList<>();
            for (Utilisateur contact : utilisateurService.listerContacts(connecte.getId())) {
                contacts.add(new EcrivainJson()
                        .ajouter("id", contact.getId())
                        .ajouter("nom", contact.getNomComplet())
                        .ajouter("email", contact.getEmail())
                        .ajouter("enLigne", ChatEndpoint.estEnLigne(contact.getId())));
            }
            repondreOk(reponse, new EcrivainJson().ajouter("contacts", contacts));
        } catch (SQLException e) {
            repondreErreurServeur(reponse, "Liste des contacts", e);
        }
    }
}
