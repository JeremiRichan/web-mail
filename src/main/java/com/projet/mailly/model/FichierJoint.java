package com.projet.mailly.model;

/** Fichier joint recu depuis le formulaire d'envoi. */
public record FichierJoint(String nomFichier, String typeContenu, byte[] contenu) {
}
