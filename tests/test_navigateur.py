"""Test des interfaces dans deux vrais navigateurs (Chromium) avec camera et micro simules.

Parcours : inscription, connexion, envoi et lecture d'un mail, chat en temps reel,
puis appel video WebRTC complet via Asterisk.

Usage :
    pip install playwright && python3 -m playwright install chromium
    python3 tests/test_navigateur.py https://ADRESSE_IP:8443/mailly [dossier_captures]
"""
import secrets
import sys
import time
from pathlib import Path

from playwright.sync_api import sync_playwright

URL_BASE = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "https://127.0.0.1:8443/mailly"
DOSSIER_CAPTURES = Path(sys.argv[2]) if len(sys.argv) > 2 else Path("captures")
CHEMIN_CHROMIUM = sys.argv[3] if len(sys.argv) > 3 else None
MOT_DE_PASSE = "Test-Navigateur-2026!"

resultats = {"reussis": 0, "echoues": 0}
erreurs_console = []


def verifier(description, condition, detail=""):
    resultats["reussis" if condition else "echoues"] += 1
    print(f"  {'OK    ' if condition else 'ECHEC '} {description} {'' if condition else detail}")


def ouvrir_navigateur(playwright, nom):
    options = {
        "headless": True,
        "args": [
            "--use-fake-ui-for-media-stream",
            "--use-fake-device-for-media-stream",
            "--ignore-certificate-errors",
            "--autoplay-policy=no-user-gesture-required",
            "--no-proxy-server",
        ],
    }
    if CHEMIN_CHROMIUM:
        options["executable_path"] = CHEMIN_CHROMIUM
    navigateur = playwright.chromium.launch(**options)
    contexte = navigateur.new_context(ignore_https_errors=True, permissions=["camera", "microphone"],
                                      viewport={"width": 1280, "height": 800}, locale="fr-FR")
    page = contexte.new_page()
    page.on("console", lambda message: erreurs_console.append(f"{nom}: {message.text}")
            if message.type == "error" else None)
    page.on("pageerror", lambda erreur: erreurs_console.append(f"{nom}: {erreur}"))
    page.on("response", lambda reponse: erreurs_console.append(f"{nom}: HTTP {reponse.status} {reponse.url}")
            if reponse.status == 404 else None)
    return navigateur, page


def inscrire_et_connecter(page, login, prenom):
    page.goto(URL_BASE + "/inscription")
    page.fill("#prenom", prenom)
    page.fill("#nom", "Navigateur")
    page.fill("#login", login)
    page.fill("#motDePasse", MOT_DE_PASSE)
    page.fill("#confirmation", MOT_DE_PASSE)
    page.click("button[type=submit]")
    page.wait_for_url("**/connexion?inscrit=1")
    verifier(f"formulaire d'inscription ({prenom})", page.is_visible("text=Compte créé"))

    page.fill("#login", login)
    page.fill("#motDePasse", MOT_DE_PASSE)
    page.click("button[type=submit]")
    page.wait_for_url("**/mail")
    verifier(f"connexion par le formulaire ({prenom})", page.is_visible("text=Messagerie"))


def tester_mail(page_alice, page_bob, login_bob):
    print("\n[Webmail]")
    page_alice.goto(URL_BASE + "/mail")
    page_alice.wait_for_selector("#listeDossiers .dossier")
    verifier("dossiers affiches", page_alice.locator("#listeDossiers .dossier").count() == 4)

    domaine = page_alice.inner_text(".identite").split("@")[1].strip()
    page_alice.click("#boutonNouveau")
    page_alice.fill("#champDestinataires", f"{login_bob}@{domaine}")
    page_alice.fill("#champSujet", "Compte rendu de réunion")
    page_alice.fill("#champCorps", "Bonjour Bob,\nle compte rendu est prêt.")
    page_alice.set_input_files("#champFichiers", files=[{
        "name": "compte-rendu.txt", "mimeType": "text/plain", "buffer": "Points abordés : 1, 2, 3".encode()}])
    page_alice.click("#boutonEnvoyer")
    page_alice.wait_for_selector("#fenetreRedaction.masque", state="attached", timeout=15000)
    verifier("envoi depuis la fenetre de redaction", page_alice.locator("#fenetreRedaction.masque").count() == 1)

    page_bob.goto(URL_BASE + "/mail")
    ligne = None
    for _ in range(10):
        page_bob.wait_for_selector("#listeMessages li")
        if page_bob.locator("#listeMessages li", has_text="Compte rendu de réunion").count() > 0:
            ligne = page_bob.locator("#listeMessages li", has_text="Compte rendu de réunion").first
            break
        time.sleep(1)
        page_bob.reload()
    verifier("mail visible dans la boite de Bob", ligne is not None)
    if ligne:
        ligne.click()
        page_bob.wait_for_selector("#lecture:not(.masque)")
        verifier("lecture du message", "le compte rendu est prêt" in page_bob.inner_text("#lectureCorps"))
        verifier("lien de piece jointe", page_bob.locator("#lecturePieces a", has_text="compte-rendu.txt").count() == 1)
        page_bob.screenshot(path=str(DOSSIER_CAPTURES / "2-messagerie.png"))


def tester_chat(page_alice, page_bob, nom_alice, nom_bob):
    print("\n[Chat]")
    page_bob.goto(URL_BASE + "/chat")
    page_alice.goto(URL_BASE + "/chat")
    page_alice.wait_for_selector("#listeContacts li")
    page_alice.locator("#listeContacts li", has_text=nom_bob).first.click()
    page_alice.wait_for_selector("#champMessage:not([disabled])")

    page_bob.wait_for_selector("#listeContacts li")
    page_bob.locator("#listeContacts li", has_text=nom_alice).first.click()
    page_bob.wait_for_selector("#champMessage:not([disabled])")

    page_alice.fill("#champMessage", "Bonjour Bob, tu es dispo pour un appel ?")
    page_alice.keyboard.press("Enter")
    page_bob.wait_for_selector(".bulle:has-text('tu es dispo')", timeout=8000)
    verifier("message affiche en temps reel chez Bob", page_bob.locator(".bulle", has_text="tu es dispo").count() == 1)
    verifier("bulle a droite chez Alice", page_alice.locator(".bulle.moi", has_text="tu es dispo").count() == 1)

    page_bob.fill("#champMessage", "Oui, appelle-moi !")
    page_bob.keyboard.press("Enter")
    page_alice.wait_for_selector(".bulle:has-text('appelle-moi')", timeout=8000)
    verifier("reponse recue par Alice", True)

    page_alice.fill("#champMessage", "<img src=x onerror=alert(1)>")
    page_alice.keyboard.press("Enter")
    page_bob.wait_for_selector(".bulle:has-text('onerror')", timeout=8000)
    verifier("code HTML affiche comme du texte (pas d'injection)", page_bob.locator(".bulle img").count() == 0)
    page_bob.screenshot(path=str(DOSSIER_CAPTURES / "3-chat.png"))


def tester_appel(page_alice, page_bob, nom_bob):
    print("\n[Appel video]")
    page_alice.goto(URL_BASE + "/appel")
    page_bob.goto(URL_BASE + "/appel")
    for page, nom in ((page_alice, "Alice"), (page_bob, "Bob")):
        try:
            page.wait_for_selector("#statutAppel:has-text('Prêt à appeler')", timeout=20000)
            verifier(f"{nom} enregistre(e) aupres d'Asterisk", True)
        except Exception:
            verifier(f"{nom} enregistre(e) aupres d'Asterisk", False, page.inner_text("#statutAppel"))

    page_alice.wait_for_selector("#listeContactsAppel li button")
    page_alice.locator("#listeContactsAppel li", has_text=nom_bob).first.locator("button").click()

    try:
        page_bob.wait_for_selector("#fenetreAppelEntrant:not(.masque)", timeout=15000)
        verifier("Bob recoit l'appel entrant", "vous appelle" in page_bob.inner_text("#texteAppelEntrant"))
    except Exception:
        verifier("Bob recoit l'appel entrant", False, page_alice.inner_text("#statutAppel"))
        return

    page_bob.click("#boutonAccepter")
    for page, nom in ((page_alice, "Alice"), (page_bob, "Bob")):
        try:
            page.wait_for_selector("#statutAppel:has-text('En communication')", timeout=20000)
            verifier(f"{nom} en communication", True)
        except Exception:
            verifier(f"{nom} en communication", False, page.inner_text("#statutAppel"))

    time.sleep(5)
    for page, nom in ((page_alice, "Alice"), (page_bob, "Bob")):
        largeur = page.evaluate("document.getElementById('videoDistante').videoWidth")
        temps = page.evaluate("document.getElementById('videoDistante').currentTime")
        verifier(f"{nom} recoit la video de l'autre ({largeur} px de large, {temps:.1f} s lues)", largeur > 0 and temps > 0)
    page_alice.screenshot(path=str(DOSSIER_CAPTURES / "4-appel-video.png"))

    page_alice.click("#boutonMicro")
    verifier("bouton micro (couper/retablir)", page_alice.inner_text("#boutonMicro") == "Rétablir le micro")

    page_alice.click("#boutonRaccrocher")
    page_bob.wait_for_selector("#statutAppel:has-text('Appel terminé')", timeout=15000)
    verifier("fin d'appel des deux cotes", "Appel terminé" in page_alice.inner_text("#statutAppel"))

    page_alice.wait_for_selector("#historiqueAppels li:has-text('terminé')", timeout=10000)
    verifier("appel inscrit comme termine dans l'historique", True)


def main():
    DOSSIER_CAPTURES.mkdir(parents=True, exist_ok=True)
    suffixe = secrets.token_hex(3)
    login_alice, login_bob = "nalice" + suffixe, "nbob" + suffixe
    lettres = "".join(secrets.choice("abcdefghijklmnopqrstuvwxyz") for _ in range(5))
    nom_alice, nom_bob = "Alice" + lettres, "Bob" + lettres
    print(f"Application : {URL_BASE}\n\n[Comptes]")

    with sync_playwright() as playwright:
        navigateur_alice, page_alice = ouvrir_navigateur(playwright, "Alice")
        navigateur_bob, page_bob = ouvrir_navigateur(playwright, "Bob")

        page_alice.goto(URL_BASE + "/connexion")
        page_alice.screenshot(path=str(DOSSIER_CAPTURES / "0-connexion.png"))

        inscrire_et_connecter(page_alice, login_alice, nom_alice)
        inscrire_et_connecter(page_bob, login_bob, nom_bob)
        page_alice.screenshot(path=str(DOSSIER_CAPTURES / "1-accueil.png"))

        tester_mail(page_alice, page_bob, login_bob)
        tester_chat(page_alice, page_bob, nom_alice, nom_bob)
        tester_appel(page_alice, page_bob, nom_bob)

        navigateur_alice.close()
        navigateur_bob.close()

    erreurs_utiles = [e for e in erreurs_console if "favicon" not in e]
    verifier("aucune erreur JavaScript ni blocage de securite (CSP) dans la console",
             not erreurs_utiles, "\n         " + "\n         ".join(erreurs_utiles[:8]))
    print(f"\nResultat : {resultats['reussis']} reussis, {resultats['echoues']} echoues")
    sys.exit(0 if resultats["echoues"] == 0 else 1)


if __name__ == "__main__":
    main()
