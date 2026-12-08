package com.projet.mailly.exception;

import java.util.Set;

/** Erreur metier sur un appel, et controles des parametres recus. */
public class AppelException extends Exception {

    private static final long serialVersionUID = 1L;

    private static final Set<String> STATUTS_VALIDES = Set.of("EN_COURS", "TERMINE", "MANQUE", "REFUSE");

    public AppelException(String message) {
        super(message);
    }

    public static void verifierCorrespondant(int appelantId, int appeleId) throws AppelException {
        if (appeleId <= 0 || appeleId == appelantId) {
            throw new AppelException("Correspondant d'appel invalide.");
        }
    }

    public static void verifierStatut(String statut) throws AppelException {
        if (statut == null || !STATUTS_VALIDES.contains(statut)) {
            throw new AppelException("Statut d'appel invalide.");
        }
    }
}
