package com.projet.mailly.web.api;

import com.projet.mailly.exception.MailException;
import com.projet.mailly.model.FichierJoint;
import com.projet.mailly.model.MessageMail;
import com.projet.mailly.model.PieceJointe;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.service.MailService;
import com.projet.mailly.util.EcrivainJson;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * API JSON du webmail.
 * GET  /api/mail/dossiers | messages | message | piece
 * POST /api/mail/envoyer | brouillon | supprimer   (jeton CSRF obligatoire)
 */
@WebServlet("/api/mail/*")
@MultipartConfig(maxFileSize = 10 * 1024 * 1024, maxRequestSize = 25 * 1024 * 1024, fileSizeThreshold = 1024 * 1024)
public class MailApiServlet extends ApiServlet {

    private static final long serialVersionUID = 1L;
    private static final int TAILLE_PAGE = 25;
    private static final int NOMBRE_MAX_FICHIERS = 10;

    private final transient MailService mailService = new MailService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        Utilisateur utilisateur = utilisateurConnecte(requete);
        String action = requete.getPathInfo() == null ? "" : requete.getPathInfo();
        try {
            switch (action) {
                case "/dossiers" -> envoyerDossiers(utilisateur, reponse);
                case "/messages" -> envoyerListe(utilisateur, requete, reponse);
                case "/message" -> envoyerMessage(utilisateur, requete, reponse);
                case "/piece" -> envoyerPiece(utilisateur, requete, reponse);
                default -> reponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (MailException e) {
            repondreErreurMail(reponse, action, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws IOException, ServletException {
        if (refuserSansJetonCsrf(requete, reponse)) {
            return;
        }
        Utilisateur utilisateur = utilisateurConnecte(requete);
        String action = requete.getPathInfo() == null ? "" : requete.getPathInfo();
        try {
            switch (action) {
                case "/envoyer" -> envoyerMail(utilisateur, requete, reponse);
                case "/brouillon" -> enregistrerBrouillon(utilisateur, requete, reponse);
                case "/supprimer" -> {
                    mailService.supprimer(utilisateur.getEmail(), requete.getParameter("dossier"),
                            entierLong(requete.getParameter("uid"), -1));
                    repondreOk(reponse, new EcrivainJson().ajouter("ok", true));
                }
                default -> reponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (MailException e) {
            repondreErreurMail(reponse, action, e);
        }
    }

    /** Erreur de saisie -> 400 avec le message ; panne IMAP/SMTP (cause presente) -> 500 journalisee. */
    private void repondreErreurMail(HttpServletResponse reponse, String action, MailException e) throws IOException {
        if (e.getCause() != null) {
            repondreErreurServeur(reponse, "Messagerie : " + action, e);
        } else {
            repondreErreurClient(reponse, e.getMessage());
        }
    }

    private void envoyerDossiers(Utilisateur utilisateur, HttpServletResponse reponse) throws MailException, IOException {
        List<EcrivainJson> dossiers = new ArrayList<>();
        for (Map.Entry<String, int[]> entree : mailService.compterDossiers(utilisateur.getEmail()).entrySet()) {
            dossiers.add(new EcrivainJson()
                    .ajouter("nom", entree.getKey())
                    .ajouter("total", entree.getValue()[0])
                    .ajouter("nonLus", entree.getValue()[1]));
        }
        repondreOk(reponse, new EcrivainJson().ajouter("dossiers", dossiers));
    }

    private void envoyerListe(Utilisateur utilisateur, HttpServletRequest requete, HttpServletResponse reponse)
            throws MailException, IOException {
        String dossier = requete.getParameter("dossier");
        int page = entier(requete.getParameter("page"), 1);
        MailService.PageMessages resultat = mailService.listerMessages(utilisateur.getEmail(), dossier, page, TAILLE_PAGE);

        List<EcrivainJson> messages = new ArrayList<>();
        for (MessageMail message : resultat.messages()) {
            messages.add(resumeJson(message));
        }
        repondreOk(reponse, new EcrivainJson()
                .ajouter("dossier", dossier)
                .ajouter("page", resultat.page())
                .ajouter("taillePage", resultat.taillePage())
                .ajouter("total", resultat.total())
                .ajouter("messages", messages));
    }

    private void envoyerMessage(Utilisateur utilisateur, HttpServletRequest requete, HttpServletResponse reponse)
            throws MailException, IOException {
        MessageMail message = mailService.lireMessage(utilisateur.getEmail(), requete.getParameter("dossier"),
                entierLong(requete.getParameter("uid"), -1));
        List<EcrivainJson> pieces = new ArrayList<>();
        for (PieceJointe piece : message.getPiecesJointes()) {
            pieces.add(new EcrivainJson()
                    .ajouter("numero", piece.getNumero())
                    .ajouter("nom", piece.getNomFichier())
                    .ajouter("type", piece.getTypeContenu())
                    .ajouter("taille", piece.getTaille()));
        }
        repondreOk(reponse, resumeJson(message)
                .ajouter("copie", message.getCopie())
                .ajouter("corps", message.getCorps())
                .ajouter("pieces", pieces));
    }

    private void envoyerPiece(Utilisateur utilisateur, HttpServletRequest requete, HttpServletResponse reponse)
            throws MailException, IOException {
        ByteArrayOutputStream tampon = new ByteArrayOutputStream();
        PieceJointe piece = mailService.telechargerPiece(utilisateur.getEmail(), requete.getParameter("dossier"),
                entierLong(requete.getParameter("uid"), -1), entier(requete.getParameter("numero"), -1), tampon);

        String nomEncode = URLEncoder.encode(piece.getNomFichier(), StandardCharsets.UTF_8).replace("+", "%20");
        reponse.setContentType("application/octet-stream");
        reponse.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + nomEncode);
        reponse.setHeader("Cache-Control", "no-store");
        reponse.setContentLength(tampon.size());
        tampon.writeTo(reponse.getOutputStream());
    }

    private void envoyerMail(Utilisateur utilisateur, HttpServletRequest requete, HttpServletResponse reponse)
            throws MailException, IOException, ServletException {
        // Les fichiers d'abord : c'est la lecture du multipart qui detecte un depassement de taille
        List<FichierJoint> fichiers = extraireFichiers(requete);
        mailService.envoyer(utilisateur, requete.getParameter("destinataires"), requete.getParameter("copie"),
                requete.getParameter("sujet"), requete.getParameter("corps"), fichiers);
        repondreOk(reponse, new EcrivainJson().ajouter("ok", true));
    }

    private void enregistrerBrouillon(Utilisateur utilisateur, HttpServletRequest requete, HttpServletResponse reponse)
            throws MailException, IOException, ServletException {
        List<FichierJoint> fichiers = extraireFichiers(requete);
        mailService.enregistrerBrouillon(utilisateur, requete.getParameter("destinataires"),
                requete.getParameter("copie"), requete.getParameter("sujet"), requete.getParameter("corps"), fichiers);
        repondreOk(reponse, new EcrivainJson().ajouter("ok", true));
    }

    /** Pieces jointes du formulaire multipart (champ "fichiers"). */
    private List<FichierJoint> extraireFichiers(HttpServletRequest requete)
            throws IOException, ServletException, MailException {
        List<FichierJoint> fichiers = new ArrayList<>();
        String typeRequete = requete.getContentType();
        if (typeRequete == null || !typeRequete.startsWith("multipart/")) {
            return fichiers;
        }

        Collection<Part> parties;
        try {
            parties = requete.getParts();
        } catch (IllegalStateException e) {
            // Levee par Tomcat quand @MultipartConfig est depasse
            throw new MailException("Pièces jointes trop volumineuses (10 Mo par fichier, 25 Mo au total).");
        }

        for (Part partie : parties) {
            boolean estFichier = "fichiers".equals(partie.getName())
                    && partie.getSubmittedFileName() != null && !partie.getSubmittedFileName().isBlank();
            if (!estFichier) {
                continue;
            }
            if (fichiers.size() >= NOMBRE_MAX_FICHIERS) {
                throw new MailException("10 pièces jointes au maximum.");
            }
            try (InputStream entree = partie.getInputStream()) {
                String type = partie.getContentType() == null ? "application/octet-stream" : partie.getContentType();
                fichiers.add(new FichierJoint(nomSimple(partie.getSubmittedFileName()), type, entree.readAllBytes()));
            }
        }
        return fichiers;
    }

    private static EcrivainJson resumeJson(MessageMail message) {
        return new EcrivainJson()
                .ajouter("uid", message.getUid())
                .ajouter("expediteur", message.getExpediteur())
                .ajouter("destinataires", message.getDestinataires())
                .ajouter("sujet", message.getSujet())
                .ajouter("date", message.getDate())
                .ajouter("lu", message.isLu())
                .ajouter("piecesJointes", message.isADesPiecesJointes());
    }

    private static String nomSimple(String nomSoumis) {
        String nom = nomSoumis.replace('\\', '/');
        nom = nom.substring(nom.lastIndexOf('/') + 1).replaceAll("[\\r\\n\"]", "_");
        return nom.length() > 150 ? nom.substring(nom.length() - 150) : nom;
    }
}
