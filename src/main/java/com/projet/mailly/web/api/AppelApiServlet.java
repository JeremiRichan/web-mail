package com.projet.mailly.web.api;

import com.projet.mailly.exception.AppelException;
import com.projet.mailly.model.Appel;
import com.projet.mailly.model.CompteSip;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.service.AppelService;
import com.projet.mailly.util.Configuration;
import com.projet.mailly.util.EcrivainJson;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@WebServlet("/api/appel/*")
public class AppelApiServlet extends ApiServlet {

    private static final long serialVersionUID = 1L;

    private final transient AppelService appelService = new AppelService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        Utilisateur utilisateur = utilisateurConnecte(requete);
        String action = requete.getPathInfo() == null ? "" : requete.getPathInfo();
        try {
            switch (action) {
                case "/identifiants" -> envoyerIdentifiants(utilisateur, reponse);
                case "/historique" -> envoyerHistorique(utilisateur, reponse);
                case "/appelant" -> envoyerAppelant(requete, reponse);
                default -> reponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (SQLException e) {
            repondreErreurServeur(reponse, "Appel : " + action, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        if (refuserSansJetonCsrf(requete, reponse)) {
            return;
        }
        Utilisateur utilisateur = utilisateurConnecte(requete);
        String action = requete.getPathInfo() == null ? "" : requete.getPathInfo();
        try {
            switch (action) {
                case "/commencer" -> {
                    int appeleId = entier(requete.getParameter("appeleId"), -1);
                    long appelId = appelService.commencer(utilisateur.getId(), appeleId);
                    String extension = appelService.extensionDe(appeleId).orElseThrow();
                    repondreOk(reponse, new EcrivainJson().ajouter("appelId", appelId).ajouter("extension", extension));
                }
                case "/terminer" -> {
                    appelService.terminer(entierLong(requete.getParameter("appelId"), -1),
                            utilisateur.getId(), requete.getParameter("statut"));
                    repondreOk(reponse, new EcrivainJson().ajouter("ok", true));
                }
                default -> reponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (AppelException e) {
            repondreErreurClient(reponse, e.getMessage());
        } catch (SQLException e) {
            repondreErreurServeur(reponse, "Appel : " + action, e);
        }
    }

    private void envoyerIdentifiants(Utilisateur utilisateur, HttpServletResponse reponse) throws SQLException, IOException {
        Optional<CompteSip> compte = appelService.compteSip(utilisateur.getId());
        if (compte.isEmpty()) {
            repondreErreurClient(reponse, "Aucun compte d'appel pour cet utilisateur.");
            return;
        }
        repondreOk(reponse, new EcrivainJson()
                .ajouter("extension", compte.get().getExtension())
                .ajouter("motDePasse", compte.get().getMotDePasseSip())
                .ajouter("serveurWss", Configuration.texte("sip.serveur.wss"))
                .ajouter("domaine", Configuration.texte("sip.domaine"))
                .ajouter("nom", utilisateur.getNomComplet()));
    }

    private void envoyerHistorique(Utilisateur utilisateur, HttpServletResponse reponse) throws SQLException, IOException {
        List<EcrivainJson> appels = new ArrayList<>();
        for (Appel appel : appelService.historique(utilisateur.getId())) {
            boolean sortant = appel.getAppelantId() == utilisateur.getId();
            appels.add(new EcrivainJson()
                    .ajouter("id", appel.getId())
                    .ajouter("sortant", sortant)
                    .ajouter("correspondant", sortant ? appel.getAppeleNom() : appel.getAppelantNom())
                    .ajouter("debut", appel.getDebut())
                    .ajouter("fin", appel.getFin())
                    .ajouter("statut", appel.getStatut()));
        }
        repondreOk(reponse, new EcrivainJson().ajouter("appels", appels));
    }

    private void envoyerAppelant(HttpServletRequest requete, HttpServletResponse reponse) throws SQLException, IOException {
        String extension = requete.getParameter("extension");
        if (extension == null || !extension.matches("\\d{1,20}")) {
            repondreErreurClient(reponse, "Extension invalide.");
            return;
        }
        Optional<Integer> utilisateurId = appelService.utilisateurDeExtension(extension);
        repondreOk(reponse, new EcrivainJson().ajouter("utilisateurId", utilisateurId.orElse(null)));
    }
}
