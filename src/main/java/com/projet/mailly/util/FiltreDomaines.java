package com.projet.mailly.util;

import java.util.Hashtable;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

/**
 * Multi-domaine "libre mais filtre" : un utilisateur peut creer son propre domaine
 * a l'inscription, sauf s'il appartient deja a un autre fournisseur de messagerie.
 *
 * Sans ce filtre, s'inscrire en "x@gmail.com" ajouterait gmail.com aux domaines
 * locaux de Postfix : les mails envoyes vers Gmail resteraient sur ce serveur.
 */
public final class FiltreDomaines {

    private static final Logger JOURNAL = Logger.getLogger(FiltreDomaines.class.getName());

    /** Resultat du controle : refus avec un message, ou acceptation (message null). */
    public record Verdict(boolean accepte, String motif) {
        static Verdict ok() {
            return new Verdict(true, null);
        }

        static Verdict refus(String motif) {
            return new Verdict(false, motif);
        }
    }

    // Grands fournisseurs : refuses meme si la verification DNS est impossible
    private static final Set<String> LISTE_NOIRE = Set.of(
            "gmail.com", "googlemail.com", "google.com",
            "yahoo.com", "yahoo.fr", "ymail.com", "rocketmail.com",
            "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "live.com", "live.fr", "msn.com",
            "microsoft.com", "icloud.com", "me.com", "mac.com", "apple.com",
            "aol.com", "aol.fr", "gmx.com", "gmx.fr", "gmx.de", "web.de",
            "proton.me", "protonmail.com", "pm.me", "tutanota.com", "tuta.io", "zoho.com",
            "yandex.com", "yandex.ru", "mail.ru", "qq.com", "163.com",
            "orange.fr", "wanadoo.fr", "free.fr", "sfr.fr", "laposte.net", "bbox.fr",
            "telma.net", "moov.mg", "blueline.mg");

    // Services DNS dynamiques : chaque sous-domaine appartient a un client different
    private static final Set<String> SUFFIXES_PARTAGES = Set.of(
            "duckdns.org", "no-ip.org", "ddns.net", "dynu.net", "freedns.afraid.org");

    private FiltreDomaines() {
    }

    /** Decide si un domaine peut etre cree par un utilisateur de ce serveur. */
    public static Verdict verifier(String domaine) {
        String nom = domaine.toLowerCase(Locale.ROOT);
        String hoteServeur = hoteServeur();

        // Le nom du serveur lui-meme est toujours autorise
        if (nom.equals(hoteServeur)) {
            return Verdict.ok();
        }

        if (appartientA(nom, LISTE_NOIRE)) {
            return Verdict.refus("Ce domaine appartient à un fournisseur de messagerie public.");
        }
        if (appartientA(nom, SUFFIXES_PARTAGES)) {
            return Verdict.refus("Ce sous-domaine appartient à un autre utilisateur du service DNS.");
        }

        try {
            String[] serveursMx = serveursMx(nom);
            if (serveursMx.length == 0) {
                // Domaine inexistant ou sans messagerie : on peut l'heberger ici
                return Verdict.ok();
            }
            for (String serveur : serveursMx) {
                if (serveur.equals(hoteServeur)) {
                    // Le proprietaire du domaine a dirige son MX vers ce serveur
                    return Verdict.ok();
                }
            }
            return Verdict.refus("Ce domaine reçoit déjà ses mails sur un autre serveur.");
        } catch (NamingException e) {
            // Choix : une panne DNS ne bloque pas les inscriptions (la liste noire reste appliquee)
            JOURNAL.log(Level.WARNING, "Verification MX impossible pour " + nom, e);
            return Verdict.ok();
        }
    }

    /** Vrai si le domaine est dans la liste ou en est un sous-domaine. */
    private static boolean appartientA(String domaine, Set<String> liste) {
        for (String entree : liste) {
            if (domaine.equals(entree) || domaine.endsWith("." + entree)) {
                return true;
            }
        }
        return false;
    }

    /** Liste les serveurs MX publies dans le DNS (sans le point final). */
    private static String[] serveursMx(String domaine) throws NamingException {
        Hashtable<String, String> environnement = new Hashtable<>();
        environnement.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        environnement.put("com.sun.jndi.dns.timeout.initial", "2000");
        environnement.put("com.sun.jndi.dns.timeout.retries", "1");

        DirContext dns = new InitialDirContext(environnement);
        try {
            Attributes attributs = dns.getAttributes(domaine, new String[] {"MX"});
            Attribute mx = attributs.get("MX");
            if (mx == null) {
                return new String[0];
            }
            String[] serveurs = new String[mx.size()];
            NamingEnumeration<?> valeurs = mx.getAll();
            for (int i = 0; valeurs.hasMore(); i++) {
                // Format d'un enregistrement : "10 mail.exemple.org."
                String[] morceaux = valeurs.next().toString().trim().split("\\s+");
                String serveur = morceaux[morceaux.length - 1].toLowerCase(Locale.ROOT);
                serveurs[i] = serveur.endsWith(".") ? serveur.substring(0, serveur.length() - 1) : serveur;
            }
            return serveurs;
        } catch (NameNotFoundException e) {
            return new String[0];
        } finally {
            dns.close();
        }
    }

    private static String hoteServeur() {
        return Configuration.texte("serveur.hote").toLowerCase(Locale.ROOT);
    }
}
