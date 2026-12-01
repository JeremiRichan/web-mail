"""Test de bout en bout de mailly (comptes, webmail, chat, appels).

Usage, sur la machine ou l'application est installee :
    pip install requests websockets
    python3 tests/test_bout_en_bout.py https://ADRESSE_IP:8443/mailly /etc/mailly/tls/ac.crt
"""
import json
import re
import secrets
import ssl
import sys
import time

import requests
from websockets.sync.client import connect

URL_BASE = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "https://127.0.0.1:8443/mailly"
AUTORITE = sys.argv[2] if len(sys.argv) > 2 else "/etc/mailly/tls/ac.crt"
MOT_DE_PASSE = "Test-Projet-2026!"

resultats = {"reussis": 0, "echoues": 0}


def verifier(description, condition, detail=""):
    if condition:
        resultats["reussis"] += 1
        print(f"  OK     {description}")
    else:
        resultats["echoues"] += 1
        print(f"  ECHEC  {description} {detail}")


def jeton_formulaire(html):
    trouve = re.search(r'name="csrf" value="([^"]+)"', html)
    return trouve.group(1) if trouve else ""


def jeton_page(html):
    trouve = re.search(r'<meta name="csrf" content="([^"]+)"', html)
    return trouve.group(1) if trouve else ""


def nouvelle_session():
    session = requests.Session()
    session.trust_env = False  # ignore les proxys et certificats de l'environnement
    session.verify = AUTORITE
    return session


def inscrire_et_connecter(login, prenom):
    session = nouvelle_session()
    page = session.get(URL_BASE + "/inscription")
    reponse = session.post(URL_BASE + "/inscription", data={
        "csrf": jeton_formulaire(page.text), "prenom": prenom, "nom": "Essai",
        "login": login, "motDePasse": MOT_DE_PASSE, "confirmation": MOT_DE_PASSE,
    }, allow_redirects=False)
    verifier(f"inscription de {login}", reponse.status_code == 302 and "inscrit=1" in reponse.headers.get("Location", ""),
             f"(HTTP {reponse.status_code})")

    page = session.get(URL_BASE + "/connexion")
    reponse = session.post(URL_BASE + "/connexion", data={
        "csrf": jeton_formulaire(page.text), "login": login, "motDePasse": MOT_DE_PASSE,
    }, allow_redirects=False)
    verifier(f"connexion de {login}", reponse.status_code == 302 and reponse.headers.get("Location", "").endswith("/mail"))

    page_connectee = session.get(URL_BASE + "/mail")
    session.headers["X-CSRF-Jeton"] = jeton_page(page_connectee.text)
    return session


def tester_comptes(suffixe):
    print("\n[Comptes]")
    session = nouvelle_session()
    page = session.get(URL_BASE + "/connexion")
    reponse = session.post(URL_BASE + "/connexion", data={
        "csrf": jeton_formulaire(page.text), "login": "inexistant" + suffixe, "motDePasse": "mauvais",
    })
    verifier("refus d'un mauvais mot de passe", "incorrect" in reponse.text)

    reponse = session.post(URL_BASE + "/connexion", data={"login": "x", "motDePasse": "y"}, allow_redirects=False)
    verifier("refus d'un formulaire sans jeton CSRF", reponse.status_code == 403)

    reponse = nouvelle_session().get(URL_BASE + "/api/contacts")
    verifier("API refusee sans session (401)", reponse.status_code == 401)

    reponse = nouvelle_session().get(URL_BASE + "/mail", allow_redirects=False)
    verifier("page protegee redirigee vers la connexion", reponse.status_code == 302)

    url_http = URL_BASE.replace("https://", "http://").replace(":8443", ":8080")
    reponse = session.get(url_http + "/connexion", allow_redirects=False)
    verifier("HTTP redirige vers HTTPS", reponse.status_code in (301, 302) and reponse.headers.get("Location", "").startswith("https://"))

    page = session.get(URL_BASE + "/connexion")
    verifier("en-tete Content-Security-Policy present", "default-src 'self'" in page.headers.get("Content-Security-Policy", ""))


def tester_mail(alice, bob, login_bob, domaine):
    print("\n[Webmail]")
    sujet = "Rapport <script>alert(1)</script> é"
    contenu_fichier = secrets.token_bytes(5000)
    reponse = alice.post(URL_BASE + "/api/mail/envoyer", data={
        "destinataires": f"{login_bob}@{domaine}", "copie": "", "sujet": sujet, "corps": "Bonjour Bob,\nvoici le rapport.",
    }, files={"fichiers": ("rapport été.bin", contenu_fichier, "application/octet-stream")})
    verifier("envoi d'un mail avec piece jointe", reponse.status_code == 200, reponse.text[:200])

    reponse = alice.post(URL_BASE + "/api/mail/envoyer", data={"destinataires": "pas-une-adresse", "sujet": "x", "corps": "x"})
    verifier("refus d'une adresse invalide", reponse.status_code == 400 and "invalide" in reponse.json().get("erreur", ""))

    reponse = alice.post(URL_BASE + "/api/mail/envoyer", data={"destinataires": f"{login_bob}@{domaine}", "sujet": "a\r\nBcc: x@y.z", "corps": "x"})
    verifier("refus d'une injection d'en-tete dans le sujet", reponse.status_code == 400)

    sans_jeton = nouvelle_session()
    sans_jeton.cookies.update(alice.cookies)
    reponse = sans_jeton.post(URL_BASE + "/api/mail/envoyer", data={"destinataires": "a@b.cd"})
    verifier("refus d'un envoi sans jeton CSRF (403)", reponse.status_code == 403)

    message_recu = None
    for _ in range(15):
        liste = bob.get(URL_BASE + "/api/mail/messages", params={"dossier": "INBOX", "page": 1}).json()
        message_recu = next((m for m in liste.get("messages", []) if m["sujet"] == sujet), None)
        if message_recu:
            break
        time.sleep(1)
    verifier("reception dans la boite de Bob", message_recu is not None)
    if not message_recu:
        return

    brut = bob.get(URL_BASE + "/api/mail/messages", params={"dossier": "INBOX"}).text
    verifier("JSON echappe (pas de balise <script> brute)", "<script>" not in brut)

    detail = bob.get(URL_BASE + "/api/mail/message", params={"dossier": "INBOX", "uid": message_recu["uid"]}).json()
    verifier("lecture du corps du message", detail.get("corps", "").startswith("Bonjour Bob"))
    verifier("piece jointe annoncee avec son nom", len(detail.get("pieces", [])) == 1 and detail["pieces"][0]["nom"] == "rapport été.bin")

    piece = bob.get(URL_BASE + "/api/mail/piece", params={"dossier": "INBOX", "uid": message_recu["uid"], "numero": 1})
    verifier("telechargement identique a l'envoi", piece.status_code == 200 and piece.content == contenu_fichier)

    dossiers = {d["nom"]: d for d in bob.get(URL_BASE + "/api/mail/dossiers").json()["dossiers"]}
    verifier("message marque comme lu", dossiers["INBOX"]["nonLus"] == 0)

    envoyes = alice.get(URL_BASE + "/api/mail/messages", params={"dossier": "Sent"}).json()
    verifier("copie dans les Envoyes d'Alice", any(m["sujet"] == sujet for m in envoyes["messages"]))

    reponse = bob.post(URL_BASE + "/api/mail/supprimer", data={"dossier": "INBOX", "uid": message_recu["uid"]})
    corbeille = bob.get(URL_BASE + "/api/mail/messages", params={"dossier": "Trash"}).json()
    verifier("suppression vers la corbeille", reponse.status_code == 200 and any(m["sujet"] == sujet for m in corbeille["messages"]))

    reponse = bob.get(URL_BASE + "/api/mail/messages", params={"dossier": "../../etc"})
    verifier("refus d'un dossier inconnu", reponse.status_code == 400)


def tester_chat(alice, bob, id_bob):
    print("\n[Chat]")
    reponse = alice.post(URL_BASE + "/api/chat/ouvrir", data={"correspondantId": id_bob})
    verifier("ouverture d'une conversation privee", reponse.status_code == 200, reponse.text[:200])
    conversation_id = reponse.json().get("conversationId")

    reponse = alice.post(URL_BASE + "/api/chat/ouvrir", data={"correspondantId": id_bob})
    verifier("meme conversation si on la rouvre", reponse.json().get("conversationId") == conversation_id)

    contexte_tls = ssl.create_default_context(cafile=AUTORITE)
    hote = URL_BASE.split("/")[2]
    url_ws = "wss://" + hote + "/" + "/".join(URL_BASE.split("/")[3:]) + "/ws/chat"

    def cookies(session):
        return "; ".join(f"{nom}={valeur}" for nom, valeur in session.cookies.items())

    with connect(url_ws, ssl=contexte_tls, additional_headers={"Cookie": cookies(alice), "Origin": "https://" + hote}) as socket_alice, \
         connect(url_ws, ssl=contexte_tls, additional_headers={"Cookie": cookies(bob), "Origin": "https://" + hote}) as socket_bob:

        time.sleep(0.5)
        contacts = alice.get(URL_BASE + "/api/contacts").json()["contacts"]
        verifier("Bob apparait en ligne", any(c["id"] == id_bob and c["enLigne"] for c in contacts))

        texte = "Salut Bob ! <b>gras</b> \"guillemets\" é"
        socket_alice.send(json.dumps({"type": "envoyer", "conversationId": conversation_id, "contenu": texte}))

        recu = None
        fin = time.time() + 5
        while time.time() < fin:
            evenement = json.loads(socket_bob.recv(timeout=5))
            if evenement.get("type") == "message":
                recu = evenement
                break
        verifier("message recu en temps reel par Bob", recu is not None and recu["contenu"] == texte)

        socket_bob.send(json.dumps({"type": "envoyer", "conversationId": 999999, "contenu": "intrusion"}))
        erreur = json.loads(socket_bob.recv(timeout=5))
        verifier("refus d'ecrire dans une conversation etrangere", erreur.get("type") == "erreur")

        socket_bob.send("pas du json")
        erreur = json.loads(socket_bob.recv(timeout=5))
        verifier("refus d'un message mal forme", erreur.get("type") == "erreur")

    with connect(url_ws, ssl=contexte_tls, additional_headers={"Cookie": cookies(alice), "Origin": "https://" + hote}) as socket_rafale:
        for _ in range(25):
            socket_rafale.send(json.dumps({"type": "ecrit", "conversationId": conversation_id}))
        limite_atteinte = False
        try:
            while True:
                evenement = json.loads(socket_rafale.recv(timeout=3))
                if evenement.get("type") == "erreur" and "Trop de messages" in evenement.get("message", ""):
                    limite_atteinte = True
                    break
        except TimeoutError:
            pass
    verifier("limite de debit du chat (anti-inondation)", limite_atteinte)

    historique = bob.get(URL_BASE + "/api/chat/messages", params={"conversationId": conversation_id}).json()
    verifier("historique enregistre en base", any(m["contenu"] == texte for m in historique.get("messages", [])))
    dernier = next((m for m in historique.get("messages", []) if m["contenu"] == texte), None)
    if dernier:
        from datetime import datetime, timezone
        ecart = abs((datetime.fromisoformat(dernier["dateEnvoi"].replace("Z", "+00:00")) - datetime.now(timezone.utc)).total_seconds())
        verifier(f"heure du message exacte (ecart {ecart:.0f} s)", ecart < 120)

    try:
        with connect(url_ws, ssl=contexte_tls, additional_headers={"Cookie": cookies(alice), "Origin": "https://site-pirate.example"}) as socket_pirate:
            socket_pirate.recv(timeout=3)
        refuse = False
    except Exception:
        refuse = True
    verifier("WebSocket refuse depuis une autre origine", refuse)


def tester_appels(alice, bob, id_bob):
    print("\n[Appels]")
    identifiants = alice.get(URL_BASE + "/api/appel/identifiants").json()
    verifier("identifiants SIP fournis", identifiants.get("extension", "").isdigit() and len(identifiants.get("motDePasse", "")) >= 20)
    verifier("adresse WSS d'Asterisk fournie", identifiants.get("serveurWss", "").startswith("wss://"))

    reponse = alice.post(URL_BASE + "/api/appel/commencer", data={"appeleId": id_bob})
    verifier("debut d'appel enregistre", reponse.status_code == 200, reponse.text[:200])
    appel_id = reponse.json().get("appelId")

    reponse = bob.post(URL_BASE + "/api/appel/terminer", data={"appelId": appel_id, "statut": "TERMINE"})
    verifier("fin d'appel enregistree par l'appele", reponse.status_code == 200)

    reponse = bob.post(URL_BASE + "/api/appel/terminer", data={"appelId": appel_id, "statut": "TERMINE"})
    verifier("un appel ne se termine qu'une fois", reponse.status_code == 400)

    historique = alice.get(URL_BASE + "/api/appel/historique").json()["appels"]
    verifier("historique des appels", any(a["id"] == appel_id and a["statut"] == "TERMINE" for a in historique))


def main():
    suffixe = secrets.token_hex(3)
    login_alice, login_bob = "alice" + suffixe, "bob" + suffixe
    print(f"Application : {URL_BASE}")

    tester_comptes(suffixe)
    print("\n[Inscription et connexion]")
    alice = inscrire_et_connecter(login_alice, "Alice")
    bob = inscrire_et_connecter(login_bob, "Bob")

    contacts = alice.get(URL_BASE + "/api/contacts").json()["contacts"]
    fiche_bob = next(c for c in contacts if c["email"].startswith(login_bob + "@"))
    domaine = fiche_bob["email"].split("@")[1]

    tester_mail(alice, bob, login_bob, domaine)
    tester_chat(alice, bob, fiche_bob["id"])
    tester_appels(alice, bob, fiche_bob["id"])

    print(f"\nResultat : {resultats['reussis']} reussis, {resultats['echoues']} echoues")
    sys.exit(0 if resultats["echoues"] == 0 else 1)


if __name__ == "__main__":
    main()
