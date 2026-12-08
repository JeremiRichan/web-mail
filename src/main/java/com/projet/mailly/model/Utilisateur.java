package com.projet.mailly.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/** Compte : login = adresse mail ; stocke en session HTTP sans son hash de mot de passe. */
public class Utilisateur implements Serializable {

    private static final long serialVersionUID = 1L;

    private int id;
    private int domaineId;
    private String login;
    private String email;
    private String motDePasseHash;
    private String nom;
    private String prenom;
    private String maildir;
    private boolean actif;
    private LocalDateTime dateCreation;

    public Utilisateur() {
    }

    public String getNomComplet() {
        return prenom + " " + nom;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getDomaineId() { return domaineId; }
    public void setDomaineId(int domaineId) { this.domaineId = domaineId; }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getMotDePasseHash() { return motDePasseHash; }
    public void setMotDePasseHash(String motDePasseHash) { this.motDePasseHash = motDePasseHash; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getPrenom() { return prenom; }
    public void setPrenom(String prenom) { this.prenom = prenom; }

    public String getMaildir() { return maildir; }
    public void setMaildir(String maildir) { this.maildir = maildir; }

    public boolean isActif() { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }

    public LocalDateTime getDateCreation() { return dateCreation; }
    public void setDateCreation(LocalDateTime dateCreation) { this.dateCreation = dateCreation; }
}
