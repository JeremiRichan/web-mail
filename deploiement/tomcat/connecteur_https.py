"""Installe les connecteurs de Tomcat dans server.xml :
   - port 80  (HTTP)  : validation Let's Encrypt, et redirection de tout le reste vers 443 ;
   - port 443 (HTTPS) : le site, avec le certificat public (Let's Encrypt).

Usage : python3 connecteur_https.py server.xml certificat.crt chaine.crt cle.key
Le script peut etre relance : il remplace son propre bloc et les anciens connecteurs.
"""
import re
import sys

MARQUEUR_DEBUT = "<!-- mailly : debut connecteurs -->"
MARQUEUR_FIN = "<!-- mailly : fin connecteurs -->"
# Anciennes versions du bloc (connecteur HTTPS seul)
ANCIENS_MARQUEURS = ("<!-- mailly : debut connecteur HTTPS -->", "<!-- mailly : fin connecteur HTTPS -->")

# Connecteurs HTTP/HTTPS remplaces par les notres (le connecteur AJP n'est pas touche)
PORTS_REMPLACES = ("80", "443", "8080", "8443")


def est_dans_un_commentaire(contenu: str, position: int) -> bool:
    debut_commentaire = contenu.rfind("<!--", 0, position)
    fin_commentaire = contenu.rfind("-->", 0, position)
    return debut_commentaire > fin_commentaire


def position_engine_actif(contenu: str) -> int:
    for correspondance in re.finditer(r'<Engine\s+name="Catalina"', contenu):
        if not est_dans_un_commentaire(contenu, correspondance.start()):
            return correspondance.start()
    return -1


def retirer_bloc(contenu: str, debut: str, fin: str) -> str:
    return re.sub(r"\s*" + re.escape(debut) + ".*?" + re.escape(fin), "", contenu, flags=re.DOTALL)


def retirer_anciens_connecteurs(contenu: str) -> str:
    motif = re.compile(r'<Connector\b[^>]*?(?:/>|>.*?</Connector\s*>)', re.DOTALL)
    ports = "|".join(PORTS_REMPLACES)
    plages = []
    for correspondance in motif.finditer(contenu):
        bloc = correspondance.group(0)
        if (not est_dans_un_commentaire(contenu, correspondance.start())
                and re.search(r'\bport\s*=\s*"(?:' + ports + ')"', bloc)):
            plages.append(correspondance.span())
    for debut, fin in reversed(plages):
        contenu = contenu[:debut] + contenu[fin:]
    return contenu


def main() -> None:
    chemin_server_xml, certificat, chaine, cle_privee = sys.argv[1:5]
    with open(chemin_server_xml, encoding="utf-8") as fichier:
        contenu = fichier.read()

    contenu = retirer_bloc(contenu, MARQUEUR_DEBUT, MARQUEUR_FIN)
    contenu = retirer_bloc(contenu, *ANCIENS_MARQUEURS)
    contenu = retirer_anciens_connecteurs(contenu)

    # maxPostSize : 26 Mo, un peu plus que la limite des pieces jointes (25 Mo)
    connecteurs = f'''{MARQUEUR_DEBUT}
    <Connector port="80" protocol="HTTP/1.1"
               connectionTimeout="20000" redirectPort="443" />

    <Connector port="443" protocol="org.apache.coyote.http11.Http11NioProtocol"
               maxThreads="150" SSLEnabled="true" maxPostSize="27262976">
      <SSLHostConfig protocols="TLSv1.2+TLSv1.3">
        <Certificate certificateFile="{certificat}"
                     certificateChainFile="{chaine}"
                     certificateKeyFile="{cle_privee}"
                     type="RSA" />
      </SSLHostConfig>
    </Connector>
    {MARQUEUR_FIN}

    '''

    position = position_engine_actif(contenu)
    if position < 0:
        sys.exit('server.xml : balise <Engine name="Catalina"> active introuvable')
    contenu = contenu[:position] + connecteurs + contenu[position:]

    with open(chemin_server_xml, "w", encoding="utf-8") as fichier:
        fichier.write(contenu)
    print("    Connecteurs Tomcat en place : HTTP 80 (redirection) et HTTPS 443")


if __name__ == "__main__":
    main()
