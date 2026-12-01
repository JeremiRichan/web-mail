package com.projet.mailly.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * Hachage SHA512-CRYPT (format "$6$", specification d'Ulrich Drepper),
 * stocke avec le prefixe {SHA512-CRYPT} que Dovecot sait verifier.
 */
public final class MotDePasse {

    private static final String PREFIXE_DOVECOT = "{SHA512-CRYPT}";
    private static final String ALPHABET = "./0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int TOURS_PAR_DEFAUT = 5000;
    private static final int TOURS_UTILISES = 50000;
    private static final int TOURS_MIN = 1000;
    private static final int TOURS_MAX = 999_999_999;
    private static final int LONGUEUR_SEL = 16;
    private static final SecureRandom ALEA = new SecureRandom();

    private static final int[][] ORDRE_OCTETS = {
        {0, 21, 42}, {22, 43, 1}, {44, 2, 23}, {3, 24, 45}, {25, 46, 4}, {47, 5, 26}, {6, 27, 48},
        {28, 49, 7}, {50, 8, 29}, {9, 30, 51}, {31, 52, 10}, {53, 11, 32}, {12, 33, 54}, {34, 55, 13},
        {56, 14, 35}, {15, 36, 57}, {37, 58, 16}, {59, 17, 38}, {18, 39, 60}, {40, 61, 19}, {62, 20, 41}
    };

    private MotDePasse() {
    }

    public static String hacher(String motDePasse) {
        StringBuilder sel = new StringBuilder(LONGUEUR_SEL);
        for (int i = 0; i < LONGUEUR_SEL; i++) {
            sel.append(ALPHABET.charAt(ALEA.nextInt(ALPHABET.length())));
        }
        return PREFIXE_DOVECOT + calculer(motDePasse, sel.toString(), TOURS_UTILISES, true);
    }

    public static boolean verifier(String motDePasse, String hashStocke) {
        if (motDePasse == null || hashStocke == null || !hashStocke.startsWith(PREFIXE_DOVECOT)) {
            return false;
        }
        String hashCrypt = hashStocke.substring(PREFIXE_DOVECOT.length());
        if (!hashCrypt.startsWith("$6$")) {
            return false;
        }

        String reste = hashCrypt.substring(3);
        int tours = TOURS_PAR_DEFAUT;
        boolean toursExplicites = false;
        if (reste.startsWith("rounds=")) {
            int finTours = reste.indexOf('$');
            if (finTours < 0) {
                return false;
            }
            try {
                tours = Integer.parseInt(reste.substring("rounds=".length(), finTours));
            } catch (NumberFormatException e) {
                return false;
            }
            toursExplicites = true;
            reste = reste.substring(finTours + 1);
        }
        int finSel = reste.indexOf('$');
        if (finSel < 0) {
            return false;
        }
        String sel = reste.substring(0, finSel);

        String recalcule = calculer(motDePasse, sel, tours, toursExplicites);
        return MessageDigest.isEqual(
                recalcule.getBytes(StandardCharsets.US_ASCII),
                hashCrypt.getBytes(StandardCharsets.US_ASCII));
    }

    static String calculer(String motDePasse, String selDemande, int toursDemandes, boolean toursExplicites) {
        byte[] octetsMotDePasse = motDePasse.getBytes(StandardCharsets.UTF_8);
        String selTronque = selDemande.length() > LONGUEUR_SEL ? selDemande.substring(0, LONGUEUR_SEL) : selDemande;
        byte[] octetsSel = selTronque.getBytes(StandardCharsets.UTF_8);
        int tours = Math.max(TOURS_MIN, Math.min(TOURS_MAX, toursDemandes));
        if (!toursExplicites) {
            tours = TOURS_PAR_DEFAUT;
        }
        int longueurMdp = octetsMotDePasse.length;

        MessageDigest empreinte = sha512();

        // Empreinte B = SHA512(mot de passe + sel + mot de passe)
        empreinte.update(octetsMotDePasse);
        empreinte.update(octetsSel);
        empreinte.update(octetsMotDePasse);
        byte[] empreinteB = empreinte.digest();

        // Empreinte A
        empreinte.update(octetsMotDePasse);
        empreinte.update(octetsSel);
        ajouterRepete(empreinte, empreinteB, longueurMdp);
        for (int bits = longueurMdp; bits > 0; bits >>= 1) {
            if ((bits & 1) != 0) {
                empreinte.update(empreinteB);
            } else {
                empreinte.update(octetsMotDePasse);
            }
        }
        byte[] resultat = empreinte.digest();

        // Sequence P
        for (int i = 0; i < longueurMdp; i++) {
            empreinte.update(octetsMotDePasse);
        }
        byte[] sequenceP = etendre(empreinte.digest(), longueurMdp);

        // Sequence S
        int repetitionsSel = 16 + (resultat[0] & 0xff);
        for (int i = 0; i < repetitionsSel; i++) {
            empreinte.update(octetsSel);
        }
        byte[] sequenceS = etendre(empreinte.digest(), octetsSel.length);

        for (int tour = 0; tour < tours; tour++) {
            boolean impair = (tour & 1) != 0;
            empreinte.update(impair ? sequenceP : resultat);
            if (tour % 3 != 0) {
                empreinte.update(sequenceS);
            }
            if (tour % 7 != 0) {
                empreinte.update(sequenceP);
            }
            empreinte.update(impair ? resultat : sequenceP);
            resultat = empreinte.digest();
        }

        StringBuilder sortie = new StringBuilder("$6$");
        if (toursExplicites) {
            sortie.append("rounds=").append(tours).append('$');
        }
        sortie.append(selTronque).append('$');
        for (int[] triplet : ORDRE_OCTETS) {
            encoder(sortie, resultat[triplet[0]], resultat[triplet[1]], resultat[triplet[2]], 4);
        }
        encoder(sortie, (byte) 0, (byte) 0, resultat[63], 2);
        return sortie.toString();
    }

    private static void ajouterRepete(MessageDigest empreinte, byte[] bloc, int longueur) {
        int restant = longueur;
        while (restant >= bloc.length) {
            empreinte.update(bloc);
            restant -= bloc.length;
        }
        empreinte.update(bloc, 0, restant);
    }

    private static byte[] etendre(byte[] bloc, int longueur) {
        byte[] sequence = new byte[longueur];
        for (int i = 0; i < longueur; i++) {
            sequence[i] = bloc[i % bloc.length];
        }
        return sequence;
    }

    private static void encoder(StringBuilder sortie, byte octet2, byte octet1, byte octet0, int nombreCaracteres) {
        int valeur = ((octet2 & 0xff) << 16) | ((octet1 & 0xff) << 8) | (octet0 & 0xff);
        for (int i = 0; i < nombreCaracteres; i++) {
            sortie.append(ALPHABET.charAt(valeur & 0x3f));
            valeur >>>= 6;
        }
    }

    private static MessageDigest sha512() {
        try {
            return MessageDigest.getInstance("SHA-512");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-512 indisponible", e);
        }
    }
}
