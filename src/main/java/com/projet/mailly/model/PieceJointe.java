package com.projet.mailly.model;

/** Description d'une piece jointe (le contenu est lu a la demande). */
public class PieceJointe {

    private int numero;
    private String nomFichier;
    private String typeContenu;
    private long taille;

    public PieceJointe() {
    }

    public PieceJointe(int numero, String nomFichier, String typeContenu, long taille) {
        this.numero = numero;
        this.nomFichier = nomFichier;
        this.typeContenu = typeContenu;
        this.taille = taille;
    }

    public int getNumero() { return numero; }
    public void setNumero(int numero) { this.numero = numero; }

    public String getNomFichier() { return nomFichier; }
    public void setNomFichier(String nomFichier) { this.nomFichier = nomFichier; }

    public String getTypeContenu() { return typeContenu; }
    public void setTypeContenu(String typeContenu) { this.typeContenu = typeContenu; }

    public long getTaille() { return taille; }
    public void setTaille(long taille) { this.taille = taille; }
}
