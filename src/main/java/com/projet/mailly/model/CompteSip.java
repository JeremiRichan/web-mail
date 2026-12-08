package com.projet.mailly.model;

/** Compte d'appel : extension (1000 + id utilisateur) et mot de passe SIP aleatoire. */
public class CompteSip {

    private int id;
    private int utilisateurId;
    private String extension;
    private String motDePasseSip;

    public CompteSip() {
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getUtilisateurId() { return utilisateurId; }
    public void setUtilisateurId(int utilisateurId) { this.utilisateurId = utilisateurId; }

    public String getExtension() { return extension; }
    public void setExtension(String extension) { this.extension = extension; }

    public String getMotDePasseSip() { return motDePasseSip; }
    public void setMotDePasseSip(String motDePasseSip) { this.motDePasseSip = motDePasseSip; }
}
