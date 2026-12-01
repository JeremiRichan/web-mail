"""Test de la signalisation SIP sur WebSocket securise (RFC 7118) avec Asterisk.

Simule deux navigateurs : enregistrement avec authentification Digest,
puis appel de A vers B pour verifier qu'Asterisk fait sonner B.

Usage :
    python3 tests/test_sip_wss.py wss://ADRESSE_IP:8089/ws /etc/mailly/tls/ac.crt EXT_A MDP_A EXT_B MDP_B
"""
import hashlib
import re
import secrets
import ssl
import sys
import time
import warnings

from websockets.sync.client import connect

URL_WSS, AUTORITE, EXTENSION_A, MOT_DE_PASSE_A, EXTENSION_B, MOT_DE_PASSE_B = sys.argv[1:7]
warnings.filterwarnings("ignore", category=DeprecationWarning)
DOMAINE_SIP = URL_WSS.split("//")[1].split(":")[0].split("/")[0]
resultats = {"reussis": 0, "echoues": 0}


def verifier(description, condition, detail=""):
    resultats["reussis" if condition else "echoues"] += 1
    print(f"  {'OK    ' if condition else 'ECHEC '} {description} {'' if condition else detail}")


def md5(texte):
    return hashlib.md5(texte.encode()).hexdigest()


class ClientSip:
    def __init__(self, extension, mot_de_passe):
        self.extension = extension
        self.mot_de_passe = mot_de_passe
        self.hote_contact = secrets.token_hex(4) + ".invalid"
        self.etiquette = secrets.token_hex(4)
        self.sequence = 1
        contexte_tls = ssl.create_default_context(cafile=AUTORITE)
        self.socket = connect(URL_WSS, ssl=contexte_tls, subprotocols=["sip"])

    def envoyer(self, texte):
        self.socket.send(texte)

    def recevoir(self, delai=5):
        return self.socket.recv(timeout=delai)

    def attendre(self, condition, delai=8):
        fin = time.time() + delai
        while time.time() < fin:
            message = self.recevoir(max(0.1, fin - time.time()))
            if condition(message):
                return message
        return None

    def reponse_digest(self, defi, methode, uri):
        royaume = re.search(r'realm="([^"]+)"', defi).group(1)
        nonce = re.search(r'nonce="([^"]+)"', defi).group(1)
        qop = "auth" if 'qop="auth' in defi or "qop=auth" in defi else None
        ha1 = md5(f"{self.extension}:{royaume}:{self.mot_de_passe}")
        ha2 = md5(f"{methode}:{uri}")
        if qop:
            cnonce, compteur = secrets.token_hex(8), "00000001"
            reponse = md5(f"{ha1}:{nonce}:{compteur}:{cnonce}:{qop}:{ha2}")
            return (f'Digest username="{self.extension}", realm="{royaume}", nonce="{nonce}", uri="{uri}", '
                    f'response="{reponse}", algorithm=MD5, cnonce="{cnonce}", qop={qop}, nc={compteur}')
        reponse = md5(f"{ha1}:{nonce}:{ha2}")
        return (f'Digest username="{self.extension}", realm="{royaume}", nonce="{nonce}", uri="{uri}", '
                f'response="{reponse}", algorithm=MD5')

    def requete(self, methode, uri, appel_id, branche, destinataire, entetes_sup="", corps="", type_corps=""):
        lignes = [
            f"{methode} {uri} SIP/2.0",
            f"Via: SIP/2.0/WSS {self.hote_contact};branch=z9hG4bK{branche}",
            "Max-Forwards: 70",
            f"To: <{destinataire}>",
            f"From: <sip:{self.extension}@{DOMAINE_SIP}>;tag={self.etiquette}",
            f"Call-ID: {appel_id}",
            f"CSeq: {self.sequence} {methode}",
            f"Contact: <sip:{self.extension}@{self.hote_contact};transport=ws>",
            "User-Agent: test-mailly",
        ]
        if entetes_sup:
            lignes.append(entetes_sup)
        if corps:
            lignes.append(f"Content-Type: {type_corps}")
        lignes.append(f"Content-Length: {len(corps.encode())}")
        return "\r\n".join(lignes) + "\r\n\r\n" + corps

    def enregistrer(self):
        uri = f"sip:{DOMAINE_SIP}"
        appel_id = secrets.token_hex(8)
        destinataire = f"sip:{self.extension}@{DOMAINE_SIP}"
        self.envoyer(self.requete("REGISTER", uri, appel_id, secrets.token_hex(6), destinataire, "Expires: 300"))
        defi = self.attendre(lambda m: m.startswith("SIP/2.0 401") or m.startswith("SIP/2.0 200"))
        if defi and defi.startswith("SIP/2.0 401"):
            entete = re.search(r"WWW-Authenticate: (.+)", defi).group(1)
            self.sequence += 1
            autorisation = "Authorization: " + self.reponse_digest(entete, "REGISTER", uri)
            self.envoyer(self.requete("REGISTER", uri, appel_id, secrets.token_hex(6), destinataire,
                                      "Expires: 300\r\n" + autorisation))
            defi = self.attendre(lambda m: m.startswith("SIP/2.0 "))
        return defi.split("\r\n")[0] if defi else "aucune reponse"


def offre_sdp():
    empreinte = ":".join(f"{octet:02X}" for octet in secrets.token_bytes(32))
    return "\r\n".join([
        "v=0", "o=- 1 1 IN IP4 127.0.0.1", "s=-", "t=0 0",
        "m=audio 9 UDP/TLS/RTP/SAVPF 111 0",
        "c=IN IP4 0.0.0.0",
        "a=rtcp:9 IN IP4 0.0.0.0",
        f"a=ice-ufrag:{secrets.token_hex(4)}",
        f"a=ice-pwd:{secrets.token_hex(12)}",
        f"a=fingerprint:sha-256 {empreinte}",
        "a=setup:actpass", "a=mid:0", "a=sendrecv", "a=rtcp-mux",
        "a=rtpmap:111 opus/48000/2", "a=rtpmap:0 PCMU/8000",
        "a=candidate:1 1 udp 2122260223 127.0.0.1 50000 typ host",
    ]) + "\r\n"


def main():
    print(f"Serveur SIP : {URL_WSS}\n\n[Enregistrement]")
    client_a = ClientSip(EXTENSION_A, MOT_DE_PASSE_A)
    client_b = ClientSip(EXTENSION_B, MOT_DE_PASSE_B)
    verifier(f"enregistrement de {EXTENSION_A}", client_a.enregistrer().startswith("SIP/2.0 200"))
    verifier(f"enregistrement de {EXTENSION_B}", client_b.enregistrer().startswith("SIP/2.0 200"))

    intrus = ClientSip(EXTENSION_A, "mauvais-mot-de-passe")
    verifier("refus d'un mauvais mot de passe SIP", not intrus.enregistrer().startswith("SIP/2.0 200"))

    print("\n[Appel de A vers B]")
    uri_b = f"sip:{EXTENSION_B}@{DOMAINE_SIP}"
    appel_id = secrets.token_hex(8)
    sdp = offre_sdp()
    client_a.sequence += 1
    client_a.envoyer(client_a.requete("INVITE", uri_b, appel_id, secrets.token_hex(6), uri_b, corps=sdp, type_corps="application/sdp"))
    defi = client_a.attendre(lambda m: re.match(r"SIP/2.0 (401|407|1\d\d|2\d\d)", m) and not m.startswith("SIP/2.0 100"))

    if defi and re.match(r"SIP/2.0 40[17]", defi):
        nom_entete = "WWW-Authenticate" if defi.startswith("SIP/2.0 401") else "Proxy-Authenticate"
        entete = re.search(nom_entete + r": (.+)", defi).group(1)
        etiquette_to = re.search(r"To: .*;tag=([^\s;]+)", defi).group(1)
        branche_ack = re.search(r"branch=(z9hG4bK[^\s;]+)", defi).group(1)
        client_a.envoyer("\r\n".join([
            f"ACK {uri_b} SIP/2.0", f"Via: SIP/2.0/WSS {client_a.hote_contact};branch={branche_ack}",
            "Max-Forwards: 70", f"To: <{uri_b}>;tag={etiquette_to}",
            f"From: <sip:{EXTENSION_A}@{DOMAINE_SIP}>;tag={client_a.etiquette}",
            f"Call-ID: {appel_id}", f"CSeq: {client_a.sequence} ACK", "Content-Length: 0"]) + "\r\n\r\n")
        client_a.sequence += 1
        nom_autorisation = "Authorization" if nom_entete == "WWW-Authenticate" else "Proxy-Authorization"
        autorisation = f"{nom_autorisation}: " + client_a.reponse_digest(entete, "INVITE", uri_b)
        client_a.envoyer(client_a.requete("INVITE", uri_b, appel_id, secrets.token_hex(6), uri_b,
                                          autorisation, sdp, "application/sdp"))
    verifier("INVITE de A authentifie et accepte par Asterisk", defi is not None)

    invitation = client_b.attendre(lambda m: m.startswith("INVITE "), delai=10)
    verifier("Asterisk fait sonner B (INVITE recu sur son WebSocket)", invitation is not None)
    if invitation:
        corps_b = invitation.split("\r\n\r\n", 1)[1]
        verifier("offre WebRTC chiffree vers B (DTLS-SRTP + ICE)",
                 "UDP/TLS/RTP/SAVPF" in corps_b and "a=fingerprint" in corps_b and "a=ice-ufrag" in corps_b)
        appelant = re.search(r"From: (.+)", invitation).group(1)
        verifier("B voit l'extension de A comme appelant", EXTENSION_A in appelant)

        entetes = {}
        for ligne in invitation.split("\r\n\r\n")[0].split("\r\n")[1:]:
            nom, _, valeur = ligne.partition(": ")
            entetes.setdefault(nom, []).append(valeur)
        occupe = "\r\n".join(
            ["SIP/2.0 486 Busy Here"]
            + [f"Via: {via}" for via in entetes.get("Via", [])]
            + [f"From: {entetes['From'][0]}", f"To: {entetes['To'][0]};tag={secrets.token_hex(4)}",
               f"Call-ID: {entetes['Call-ID'][0]}", f"CSeq: {entetes['CSeq'][0]}", "Content-Length: 0"]) + "\r\n\r\n"
        client_b.envoyer(occupe)
        refus = client_a.attendre(lambda m: re.match(r"SIP/2.0 [4-6]\d\d", m) is not None, delai=10)
        verifier("le refus de B revient jusqu'a A", refus is not None and "486" in refus.split("\r\n")[0])

    print(f"\nResultat : {resultats['reussis']} reussis, {resultats['echoues']} echoues")
    sys.exit(0 if resultats["echoues"] == 0 else 1)


if __name__ == "__main__":
    main()
