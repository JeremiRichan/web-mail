package com.projet.mailly.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** Parametres lus dans /etc/mailly/mailly.properties (hors du WAR). */
public final class Configuration {

    private static final String CHEMIN_PAR_DEFAUT = "/etc/mailly/mailly.properties";
    private static volatile Properties proprietes;

    /** Empeche l'instanciation. */
    private Configuration() {
    }

    /** Charge les proprietes depuis /etc/mailly ou MAILLY_CONFIG. */
    public static void charger() {
        String chemin = System.getenv().getOrDefault("MAILLY_CONFIG", CHEMIN_PAR_DEFAUT);
        Path fichier = Paths.get(chemin);
        Properties lues = new Properties();
        try (InputStream entree = Files.newInputStream(fichier)) {
            lues.load(entree);
        } catch (IOException e) {
            throw new IllegalStateException("Fichier de configuration illisible : " + chemin, e);
        }
        proprietes = lues;
    }

    /** Retourne une propriete obligatoire, non vide. */
    public static String texte(String cle) {
        if (proprietes == null) {
            charger();
        }
        String valeur = proprietes.getProperty(cle);
        if (valeur == null || valeur.isBlank()) {
            throw new IllegalStateException("Parametre manquant dans la configuration : " + cle);
        }
        return valeur.trim();
    }

    /** Retourne une propriete obligatoire sous forme entiere. */
    public static int entier(String cle) {
        return Integer.parseInt(texte(cle));
    }
}
