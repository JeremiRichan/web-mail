"""Installe un unique connecteur HTTPS 8443 dans le server.xml de Tomcat."""
import re
import sys

MARQUEUR_DEBUT = "<!-- mailly : debut connecteur HTTPS -->"
MARQUEUR_FIN = "<!-- mailly : fin connecteur HTTPS -->"


def est_dans_un_commentaire(contenu: str, position: int) -> bool:
    debut_commentaire = contenu.rfind("<!--", 0, position)
    fin_commentaire = contenu.rfind("-->", 0, position)
    return debut_commentaire > fin_commentaire


def position_engine_actif(contenu: str) -> int:
    for correspondance in re.finditer(r'<Engine\s+name="Catalina"', contenu):
        if not est_dans_un_commentaire(contenu, correspondance.start()):
            return correspondance.start()
    return -1


def retirer_connecteurs_8443(contenu: str) -> str:
    motif = re.compile(r'<Connector\b[^>]*?(?:/>|>.*?</Connector\s*>)', re.DOTALL)
    plages = []
    for correspondance in motif.finditer(contenu):
        bloc = correspondance.group(0)
        if (not est_dans_un_commentaire(contenu, correspondance.start())
                and re.search(r'\bport\s*=\s*"8443"', bloc)):
            plages.append(correspondance.span())
    for debut, fin in reversed(plages):
        contenu = contenu[:debut] + contenu[fin:]
    return contenu


def main() -> None:
    chemin_server_xml, certificat, cle_privee = sys.argv[1], sys.argv[2], sys.argv[3]
    with open(chemin_server_xml, encoding="utf-8") as fichier:
        contenu = fichier.read()

    contenu = re.sub(r"\s*" + re.escape(MARQUEUR_DEBUT) + ".*?" + re.escape(MARQUEUR_FIN),
                     "", contenu, flags=re.DOTALL)
    contenu = retirer_connecteurs_8443(contenu)

    connecteur = f'''{MARQUEUR_DEBUT}
    <Connector port="8443" protocol="org.apache.coyote.http11.Http11NioProtocol"
               maxThreads="150" SSLEnabled="true" maxPostSize="27262976">
      <SSLHostConfig protocols="TLSv1.2+TLSv1.3">
        <Certificate certificateFile="{certificat}"
                     certificateKeyFile="{cle_privee}"
                     type="RSA" />
      </SSLHostConfig>
    </Connector>
    {MARQUEUR_FIN}

    '''

    position = position_engine_actif(contenu)
    if position < 0:
        sys.exit('server.xml : balise <Engine name="Catalina"> active introuvable')
    contenu = contenu[:position] + connecteur + contenu[position:]
    with open(chemin_server_xml, "w", encoding="utf-8") as fichier:
        fichier.write(contenu)
    print("    Connecteur HTTPS 8443 unique en place")


if __name__ == "__main__":
    main()
