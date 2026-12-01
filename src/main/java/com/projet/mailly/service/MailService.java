package com.projet.mailly.service;

import com.projet.mailly.exception.MailException;
import com.projet.mailly.model.FichierJoint;
import com.projet.mailly.model.MessageMail;
import com.projet.mailly.model.PieceJointe;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.util.ConfianceTls;
import com.projet.mailly.util.Configuration;
import jakarta.activation.DataHandler;
import jakarta.mail.Address;
import jakarta.mail.FetchProfile;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.util.ByteArrayDataSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class MailService {

    public static final List<String> DOSSIERS = List.of("INBOX", "Sent", "Drafts", "Trash");
    private static final int TAILLE_MAX_CORPS_AFFICHE = 200_000;
    private static final String DELAI_RESEAU_MS = "15000";

    /** Resultat d'une page de la liste des messages. */
    public record PageMessages(List<MessageMail> messages, int total, int page, int taillePage) {
    }

    public Map<String, int[]> compterDossiers(String email) throws MailException {
        Map<String, int[]> compteurs = new LinkedHashMap<>();
        try (Store boite = ouvrirBoite(email)) {
            for (String nomDossier : DOSSIERS) {
                Folder dossier = boite.getFolder(nomDossier);
                if (dossier.exists()) {
                    compteurs.put(nomDossier, new int[] {dossier.getMessageCount(), dossier.getUnreadMessageCount()});
                } else {
                    compteurs.put(nomDossier, new int[] {0, 0});
                }
            }
        } catch (MessagingException e) {
            throw new MailException("Boîte aux lettres indisponible.", e);
        }
        return compteurs;
    }

    public PageMessages listerMessages(String email, String nomDossier, int page, int taillePage) throws MailException {
        MailException.verifierDossier(nomDossier);
        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_ONLY);
            try {
                int total = dossier.getMessageCount();
                int pageValide = Math.max(1, page);
                int dernier = total - (pageValide - 1) * taillePage;
                int premier = Math.max(1, dernier - taillePage + 1);
                List<MessageMail> resultat = new ArrayList<>();
                if (dernier >= 1) {
                    Message[] messages = dossier.getMessages(premier, dernier);
                    FetchProfile profil = new FetchProfile();
                    profil.add(FetchProfile.Item.ENVELOPE);
                    profil.add(FetchProfile.Item.FLAGS);
                    profil.add(FetchProfile.Item.CONTENT_INFO);
                    profil.add(UIDFolder.FetchProfileItem.UID);
                    dossier.fetch(messages, profil);
                    UIDFolder dossierUid = (UIDFolder) dossier;
                    for (int i = messages.length - 1; i >= 0; i--) {
                        resultat.add(resume(messages[i], dossierUid.getUID(messages[i])));
                    }
                }
                return new PageMessages(resultat, total, pageValide, taillePage);
            } finally {
                dossier.close(false);
            }
        } catch (MessagingException e) {
            throw new MailException("Impossible de lister les messages.", e);
        }
    }

    public MessageMail lireMessage(String email, String nomDossier, long uid) throws MailException {
        MailException.verifierDossier(nomDossier);
        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_WRITE);
            try {
                Message message = ((UIDFolder) dossier).getMessageByUID(uid);
                if (message == null) {
                    throw new MailException("Message introuvable.");
                }
                MessageMail lu = resume(message, uid);
                ExtractionCorps extraction = new ExtractionCorps();
                extraction.parcourir(message);
                String corps = extraction.texte != null ? extraction.texte
                        : extraction.html != null ? htmlVersTexte(extraction.html) : "";
                if (corps.length() > TAILLE_MAX_CORPS_AFFICHE) {
                    corps = corps.substring(0, TAILLE_MAX_CORPS_AFFICHE) + "\n[…message tronqué…]";
                }
                lu.setCorps(corps);
                lu.getPiecesJointes().addAll(extraction.pieces);
                lu.setADesPiecesJointes(!extraction.pieces.isEmpty());
                message.setFlag(Flags.Flag.SEEN, true);
                lu.setLu(true);
                return lu;
            } finally {
                dossier.close(false);
            }
        } catch (MessagingException | IOException e) {
            throw new MailException("Impossible de lire le message.", e);
        }
    }

    /** Ecrit la piece jointe dans le flux de sortie et renvoie son nom et son type. */
    public PieceJointe telechargerPiece(String email, String nomDossier, long uid, int numero, OutputStream sortie)
            throws MailException {
        MailException.verifierDossier(nomDossier);
        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_ONLY);
            try {
                Message message = ((UIDFolder) dossier).getMessageByUID(uid);
                if (message == null) {
                    throw new MailException("Message introuvable.");
                }
                ExtractionCorps extraction = new ExtractionCorps();
                extraction.parcourir(message);
                if (numero < 1 || numero > extraction.partiesJointes.size()) {
                    throw new MailException("Pièce jointe introuvable.");
                }
                Part partie = extraction.partiesJointes.get(numero - 1);
                PieceJointe description = extraction.pieces.get(numero - 1);
                try (InputStream entree = partie.getInputStream()) {
                    entree.transferTo(sortie);
                }
                return description;
            } finally {
                dossier.close(false);
            }
        } catch (MessagingException | IOException e) {
            throw new MailException("Impossible de télécharger la pièce jointe.", e);
        }
    }

    public void envoyer(Utilisateur expediteur, String destinataires, String copie, String sujet,
                        String corps, List<FichierJoint> fichiers) throws MailException {
        String[] adressesA = MailException.verifierDestinataires(destinataires, true);
        String[] adressesCopie = MailException.verifierDestinataires(copie, false);
        MailException.verifierSujet(sujet);
        MailException.verifierCorps(corps);

        try {
            Session sessionSmtp = Session.getInstance(proprietesSmtp());
            MimeMessage message = new MimeMessage(sessionSmtp);
            message.setFrom(new InternetAddress(expediteur.getEmail(), expediteur.getNomComplet(), "UTF-8"));
            message.setRecipients(Message.RecipientType.TO, convertir(adressesA));
            if (adressesCopie.length > 0) {
                message.setRecipients(Message.RecipientType.CC, convertir(adressesCopie));
            }
            message.setSubject(sujet == null ? "" : sujet, "UTF-8");
            message.setSentDate(new Date());

            String texte = corps == null ? "" : corps;
            if (fichiers == null || fichiers.isEmpty()) {
                message.setText(texte, "UTF-8");
            } else {
                MimeMultipart contenu = new MimeMultipart();
                MimeBodyPart partieTexte = new MimeBodyPart();
                partieTexte.setText(texte, "UTF-8");
                contenu.addBodyPart(partieTexte);
                for (FichierJoint fichier : fichiers) {
                    MimeBodyPart partieFichier = new MimeBodyPart();
                    partieFichier.setDataHandler(new DataHandler(
                            new ByteArrayDataSource(fichier.contenu(), fichier.typeContenu())));
                    partieFichier.setFileName(MimeUtility.encodeText(fichier.nomFichier(), "UTF-8", null));
                    partieFichier.setDisposition(Part.ATTACHMENT);
                    contenu.addBodyPart(partieFichier);
                }
                message.setContent(contenu);
            }
            message.saveChanges();
            Transport.send(message);

            copierDansEnvoyes(expediteur.getEmail(), message);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailException("L'envoi a échoué.", e);
        }
    }

    public void supprimer(String email, String nomDossier, long uid) throws MailException {
        MailException.verifierDossier(nomDossier);
        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_WRITE);
            try {
                Message message = ((UIDFolder) dossier).getMessageByUID(uid);
                if (message == null) {
                    throw new MailException("Message introuvable.");
                }
                if (!"Trash".equals(nomDossier)) {
                    Folder corbeille = boite.getFolder("Trash");
                    if (!corbeille.exists()) {
                        corbeille.create(Folder.HOLDS_MESSAGES);
                    }
                    dossier.copyMessages(new Message[] {message}, corbeille);
                }
                message.setFlag(Flags.Flag.DELETED, true);
            } finally {
                dossier.close(true);
            }
        } catch (MessagingException e) {
            throw new MailException("Impossible de supprimer le message.", e);
        }
    }

    private void copierDansEnvoyes(String email, MimeMessage message) throws MessagingException {
        try (Store boite = ouvrirBoite(email)) {
            Folder envoyes = boite.getFolder("Sent");
            if (!envoyes.exists()) {
                envoyes.create(Folder.HOLDS_MESSAGES);
            }
            message.setFlag(Flags.Flag.SEEN, true);
            envoyes.appendMessages(new Message[] {message});
        }
    }

    private Store ouvrirBoite(String email) throws MessagingException {
        Properties proprietes = new Properties();
        proprietes.put("mail.store.protocol", "imap");
        proprietes.put("mail.imap.host", Configuration.texte("imap.hote"));
        proprietes.put("mail.imap.port", Configuration.texte("imap.port"));
        proprietes.put("mail.imap.starttls.enable", "true");
        proprietes.put("mail.imap.starttls.required", "true");
        proprietes.put("mail.imap.ssl.socketFactory", ConfianceTls.fabriqueSockets());
        proprietes.put("mail.imap.ssl.checkserveridentity", "true");
        proprietes.put("mail.imap.connectiontimeout", DELAI_RESEAU_MS);
        proprietes.put("mail.imap.timeout", DELAI_RESEAU_MS);

        Store boite = Session.getInstance(proprietes).getStore("imap");
        String loginMaitre = email + "*" + Configuration.texte("imap.utilisateur.maitre");
        boite.connect(loginMaitre, Configuration.texte("imap.mot.de.passe.maitre"));
        return boite;
    }

    private Properties proprietesSmtp() {
        Properties proprietes = new Properties();
        proprietes.put("mail.smtp.host", Configuration.texte("smtp.hote"));
        proprietes.put("mail.smtp.port", Configuration.texte("smtp.port"));
        proprietes.put("mail.smtp.starttls.enable", "true");
        proprietes.put("mail.smtp.ssl.socketFactory", ConfianceTls.fabriqueSockets());
        proprietes.put("mail.smtp.ssl.checkserveridentity", "true");
        proprietes.put("mail.smtp.connectiontimeout", DELAI_RESEAU_MS);
        proprietes.put("mail.smtp.timeout", DELAI_RESEAU_MS);
        return proprietes;
    }

    private static InternetAddress[] convertir(String[] adresses) throws AddressException {
        InternetAddress[] resultat = new InternetAddress[adresses.length];
        for (int i = 0; i < adresses.length; i++) {
            resultat[i] = new InternetAddress(adresses[i], true);
        }
        return resultat;
    }

    private static MessageMail resume(Message message, long uid) throws MessagingException {
        MessageMail resume = new MessageMail();
        resume.setUid(uid);
        resume.setExpediteur(listeAdresses(message.getFrom()));
        resume.setDestinataires(listeAdresses(message.getRecipients(Message.RecipientType.TO)));
        resume.setCopie(listeAdresses(message.getRecipients(Message.RecipientType.CC)));
        resume.setSujet(message.getSubject() == null ? "(sans sujet)" : message.getSubject());
        Date date = message.getSentDate() != null ? message.getSentDate() : message.getReceivedDate();
        resume.setDate(date);
        resume.setLu(message.isSet(Flags.Flag.SEEN));
        resume.setADesPiecesJointes(message.isMimeType("multipart/mixed"));
        return resume;
    }

    private static String listeAdresses(Address[] adresses) {
        if (adresses == null || adresses.length == 0) {
            return "";
        }
        StringBuilder texte = new StringBuilder();
        for (Address adresse : adresses) {
            if (texte.length() > 0) {
                texte.append(", ");
            }
            texte.append(adresse instanceof InternetAddress internet ? internet.toUnicodeString() : adresse.toString());
        }
        return texte.toString();
    }

    static String htmlVersTexte(String html) {
        String sansBlocs = html.replaceAll("(?is)<(script|style|head)[^>]*>.*?</\\1>", " ");
        String avecSauts = sansBlocs.replaceAll("(?i)<br\\s*/?>|</p>|</div>|</li>|</tr>|</h[1-6]>", "\n");
        String sansBalises = avecSauts.replaceAll("<[^>]+>", "");
        String decode = sansBalises.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&");
        return decode.replaceAll("[ \\t]+", " ").replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n").strip();
    }

    /** Parcourt la structure MIME : texte, HTML et pieces jointes. */
    private static final class ExtractionCorps {

        private String texte;
        private String html;
        private final List<PieceJointe> pieces = new ArrayList<>();
        private final List<Part> partiesJointes = new ArrayList<>();

        void parcourir(Part partie) throws MessagingException, IOException {
            String disposition = partie.getDisposition();
            String nomFichier = partie.getFileName();
            boolean estJointe = Part.ATTACHMENT.equalsIgnoreCase(disposition)
                    || (nomFichier != null && !partie.isMimeType("multipart/*"));

            if (estJointe) {
                String nomDecode = nomFichier == null ? "piece-jointe" : MimeUtility.decodeText(nomFichier);
                String type = partie.getContentType() == null ? "application/octet-stream"
                        : partie.getContentType().split(";")[0].trim();
                partiesJointes.add(partie);
                pieces.add(new PieceJointe(pieces.size() + 1, nomDecode, type, Math.max(0, partie.getSize())));
            } else if (partie.isMimeType("text/plain") && texte == null) {
                texte = lireTexte(partie);
            } else if (partie.isMimeType("text/html") && html == null) {
                html = lireTexte(partie);
            } else if (partie.isMimeType("multipart/*")) {
                Multipart multipart = (Multipart) partie.getContent();
                for (int i = 0; i < multipart.getCount(); i++) {
                    parcourir(multipart.getBodyPart(i));
                }
            } else if (partie.isMimeType("message/rfc822")) {
                parcourir((Part) partie.getContent());
            }
        }

        private static String lireTexte(Part partie) throws MessagingException, IOException {
            Object contenu = partie.getContent();
            if (contenu instanceof String chaine) {
                return chaine;
            }
            try (InputStream entree = partie.getInputStream()) {
                return new String(entree.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
    }
}
