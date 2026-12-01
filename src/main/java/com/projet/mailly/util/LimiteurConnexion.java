package com.projet.mailly.util;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Blocage temporaire apres trop d'echecs de connexion (login + adresse IP). */
public final class LimiteurConnexion {

    private static final int ECHECS_MAX = 5;
    private static final Duration DUREE_BLOCAGE = Duration.ofMinutes(5);
    private static final int TAILLE_MAX = 10_000;
    private static final ConcurrentMap<String, Etat> ETATS = new ConcurrentHashMap<>();

    private LimiteurConnexion() {
    }

    private static final class Etat {
        private int nombreEchecs;
        private Instant bloqueJusqua = Instant.EPOCH;
    }

    private static String cle(String login, String adresseIp) {
        String loginNormalise = login == null ? "" : login.trim().toLowerCase();
        return loginNormalise + "|" + adresseIp;
    }

    public static boolean estBloque(String login, String adresseIp) {
        Etat etat = ETATS.get(cle(login, adresseIp));
        if (etat == null) {
            return false;
        }
        synchronized (etat) {
            return Instant.now().isBefore(etat.bloqueJusqua);
        }
    }

    public static void enregistrerEchec(String login, String adresseIp) {
        if (ETATS.size() > TAILLE_MAX) {
            purgerEtatsExpires();
        }
        Etat etat = ETATS.computeIfAbsent(cle(login, adresseIp), cleEtat -> new Etat());
        synchronized (etat) {
            etat.nombreEchecs++;
            if (etat.nombreEchecs >= ECHECS_MAX) {
                etat.bloqueJusqua = Instant.now().plus(DUREE_BLOCAGE);
                etat.nombreEchecs = 0;
            }
        }
    }

    public static void enregistrerReussite(String login, String adresseIp) {
        ETATS.remove(cle(login, adresseIp));
    }

    // Evite qu'une rafale de logins inventes remplisse la memoire
    private static void purgerEtatsExpires() {
        Instant maintenant = Instant.now();
        ETATS.entrySet().removeIf(entree -> {
            synchronized (entree.getValue()) {
                return maintenant.isAfter(entree.getValue().bloqueJusqua);
            }
        });
    }
}
