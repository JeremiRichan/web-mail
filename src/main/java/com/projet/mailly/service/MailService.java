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
import jakarta.mail.internet.ContentType;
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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Webmail : lecture par IMAP (Dovecot), envoi par SMTP (Postfix).
 *
 * L'application ne connait pas le mot de passe des utilisateurs : elle ouvre
 * chaque boite avec l'utilisateur maitre Dovecot ("adresse*webmail").
 */
public class MailService {

    public static final List<String> DOSSIERS = List.of("INBOX", "Sent", "Drafts", "Trash");

    private static final int TAILLE_MAX_CORPS_AFFICHE = 200_000;
    private static final String DELAI_RESEAU_MS = "15000";
    private static final Pattern ENTITE_NUMERIQUE = Pattern.compile("&#(x[0-9a-fA-F]{1,6}|[0-9]{1,7});");

    /** Une page de la liste des messages d'un dossier. */
    public record PageMessages(List<MessageMail> messages, int total, int page, int taillePage) {
    }

    // ===================== Lecture =====================

    /** Nombre total et nombre de non lus pour chacun des 4 dossiers. */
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

    /** Page de messages, du plus recent au plus ancien. */
    public PageMessages listerMessages(String email, String nomDossier, int page, int taillePage) throws MailException {
        MailException.verifierDossier(nomDossier);

        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_ONLY);
            try {
                // IMAP numerote de 1 (le plus ancien) a total (le plus recent)
                int total = dossier.getMessageCount();
                int pageValide = Math.max(1, page);
                int dernier = total - (pageValide - 1) * taillePage;
                int premier = Math.max(1, dernier - taillePage + 1);

                List<MessageMail> resultat = new ArrayList<>();
                if (dernier >= 1) {
                    Message[] messages = dossier.getMessages(premier, dernier);

                    // Un seul aller-retour IMAP pour les en-tetes de toute la page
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

    /** Message complet (corps en texte brut + liste des pieces jointes) ; il passe en "lu". */
    public MessageMail lireMessage(String email, String nomDossier, long uid) throws MailException {
        MailException.verifierDossier(nomDossier);

        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_WRITE);
            try {
                Message message = trouverParUid(dossier, uid);
                MessageMail lu = resume(message, uid);

                ExtractionCorps extraction = new ExtractionCorps();
                extraction.parcourir(message);

                // Le texte brut est prefere ; sinon le HTML est converti (jamais affiche tel quel)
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

    /** Ecrit la piece jointe n° numero dans le flux et renvoie sa description. */
    public PieceJointe telechargerPiece(String email, String nomDossier, long uid, int numero, OutputStream sortie)
            throws MailException {
        MailException.verifierDossier(nomDossier);

        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_ONLY);
            try {
                Message message = trouverParUid(dossier, uid);
                ExtractionCorps extraction = new ExtractionCorps();
                extraction.parcourir(message);

                if (numero < 1 || numero > extraction.partiesJointes.size()) {
                    throw new MailException("Pièce jointe introuvable.");
                }
                try (InputStream entree = extraction.partiesJointes.get(numero - 1).getInputStream()) {
                    entree.transferTo(sortie);
                }
                return extraction.pieces.get(numero - 1);
            } finally {
                dossier.close(false);
            }
        } catch (MessagingException | IOException e) {
            throw new MailException("Impossible de télécharger la pièce jointe.", e);
        }
    }

    // ===================== Ecriture =====================

    /** Envoie le message par Postfix puis en garde une copie dans "Sent". */
    public void envoyer(Utilisateur expediteur, String destinataires, String copie, String sujet,
                        String corps, List<FichierJoint> fichiers) throws MailException {
        String[] adressesA = MailException.verifierDestinataires(destinataires, true);
        String[] adressesCopie = MailException.verifierDestinataires(copie, false);
        MailException.verifierSujet(sujet);
        MailException.verifierCorps(corps);

        try {
            MimeMessage message = construireMessage(expediteur, adressesA, adressesCopie, sujet, corps, fichiers);
            Transport.send(message);
            message.setFlag(Flags.Flag.SEEN, true);
            ajouterAuDossier(expediteur.getEmail(), "Sent", message);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailException("L'envoi a échoué.", e);
        }
    }

    /** Enregistre un brouillon dans "Drafts" sans rien envoyer (destinataires facultatifs). */
    public void enregistrerBrouillon(Utilisateur expediteur, String destinataires, String copie, String sujet,
                                     String corps, List<FichierJoint> fichiers) throws MailException {
        String[] adressesA = MailException.verifierDestinataires(destinataires, false);
        String[] adressesCopie = MailException.verifierDestinataires(copie, false);
        MailException.verifierSujet(sujet);
        MailException.verifierCorps(corps);

        try {
            MimeMessage message = construireMessage(expediteur, adressesA, adressesCopie, sujet, corps, fichiers);
            message.setFlag(Flags.Flag.DRAFT, true);
            message.setFlag(Flags.Flag.SEEN, true);
            ajouterAuDossier(expediteur.getEmail(), "Drafts", message);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailException("Enregistrement du brouillon impossible.", e);
        }
    }

    /** Hors corbeille : copie dans "Trash" puis suppression. Dans la corbeille : suppression definitive. */
    public void supprimer(String email, String nomDossier, long uid) throws MailException {
        MailException.verifierDossier(nomDossier);

        try (Store boite = ouvrirBoite(email)) {
            Folder dossier = boite.getFolder(nomDossier);
            dossier.open(Folder.READ_WRITE);
            try {
                Message message = trouverParUid(dossier, uid);
                if (!"Trash".equals(nomDossier)) {
                    dossier.copyMessages(new Message[] {message}, dossierExistant(boite, "Trash"));
                }
                message.setFlag(Flags.Flag.DELETED, true);
            } finally {
                dossier.close(true);   // true = EXPUNGE des messages marques supprimes
            }
        } catch (MessagingException e) {
            throw new MailException("Impossible de supprimer le message.", e);
        }
    }

    /** Message MIME commun a l'envoi et au brouillon : texte seul, ou texte + pieces jointes. */
    private MimeMessage construireMessage(Utilisateur expediteur, String[] adressesA, String[] adressesCopie,
                                          String sujet, String corps, List<FichierJoint> fichiers)
            throws MessagingException, UnsupportedEncodingException {

        MimeMessage message = new MimeMessage(Session.getInstance(proprietesSmtp()));
        message.setFrom(new InternetAddress(expediteur.getEmail(), expediteur.getNomComplet(), "UTF-8"));
        if (adressesA.length > 0) {
            message.setRecipients(Message.RecipientType.TO, convertir(adressesA));
        }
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
        return message;
    }

    private void ajouterAuDossier(String email, String nomDossier, MimeMessage message) throws MessagingException {
        try (Store boite = ouvrirBoite(email)) {
            dossierExistant(boite, nomDossier).appendMessages(new Message[] {message});
        }
    }

    // ===================== Connexions IMAP / SMTP =====================

    /** Connexion IMAP en STARTTLS obligatoire, certificat verifie, via l'utilisateur maitre. */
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

    // ===================== Outils =====================

    private static Message trouverParUid(Folder dossier, long uid) throws MessagingException, MailException {
        Message message = ((UIDFolder) dossier).getMessageByUID(uid);
        if (message == null) {
            throw new MailException("Message introuvable.");
        }
        return message;
    }

    /** Renvoie le dossier, en le creant s'il n'existe pas encore. */
    private static Folder dossierExistant(Store boite, String nomDossier) throws MessagingException {
        Folder dossier = boite.getFolder(nomDossier);
        if (!dossier.exists()) {
            dossier.create(Folder.HOLDS_MESSAGES);
        }
        return dossier;
    }

    private static InternetAddress[] convertir(String[] adresses) throws AddressException {
        InternetAddress[] resultat = new InternetAddress[adresses.length];
        for (int i = 0; i < adresses.length; i++) {
            resultat[i] = new InternetAddress(adresses[i], true);
        }
        return resultat;
    }

    /** En-tetes utiles a la liste des messages. */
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
        // Approximation sans telecharger le corps : multipart/mixed contient en general des pieces jointes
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

    /** Conversion grossiere HTML -> texte (le HTML recu n'est jamais affiche, par securite). */
    static String htmlVersTexte(String html) {
        String sansBlocs = html.replaceAll("(?is)<(script|style|head)[^>]*>.*?</\\1>", " ");
        String avecSauts = sansBlocs.replaceAll("(?i)<br\\s*/?>|</p>|</div>|</li>|</tr>|</h[1-6]>", "\n");
        String sansBalises = avecSauts.replaceAll("<[^>]+>", "");

        String decode = decoderEntitesNumeriques(sansBalises)
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&amp;", "&");
        return decode.replaceAll("[ \\t]+", " ").replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n").strip();
    }

    /** &#233; et &#xE9; deviennent "é". */
    private static String decoderEntitesNumeriques(String texte) {
        Matcher correspondance = ENTITE_NUMERIQUE.matcher(texte);
        StringBuilder sortie = new StringBuilder();
        while (correspondance.find()) {
            String code = correspondance.group(1);
            int point = code.startsWith("x") ? Integer.parseInt(code.substring(1), 16) : Integer.parseInt(code);
            String remplacement = Character.isValidCodePoint(point) ? new String(Character.toChars(point)) : "";
            correspondance.appendReplacement(sortie, Matcher.quoteReplacement(remplacement));
        }
        correspondance.appendTail(sortie);
        return sortie.toString();
    }

    /** Parcourt l'arbre MIME : premier texte brut, premier HTML, et toutes les pieces jointes. */
    private static final class ExtractionCorps {

        private String texte;
        private String html;
        private final List<PieceJointe> pieces = new ArrayList<>();
        private final List<Part> partiesJointes = new ArrayList<>();

        void parcourir(Part partie) throws MessagingException, IOException {
            String nomFichier = partie.getFileName();
            boolean estJointe = Part.ATTACHMENT.equalsIgnoreCase(partie.getDisposition())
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
            // Contenu non decode par Jakarta Mail : on lit les octets avec le charset annonce
            try (InputStream entree = partie.getInputStream()) {
                return new String(entree.readAllBytes(), charsetDe(partie));
            }
        }

        private static Charset charsetDe(Part partie) {
            try {
                String nom = new ContentType(partie.getContentType()).getParameter("charset");
                return nom == null ? StandardCharsets.UTF_8 : Charset.forName(MimeUtility.javaCharset(nom));
            } catch (Exception e) {
                return StandardCharsets.UTF_8;
            }
        }
    }
}
