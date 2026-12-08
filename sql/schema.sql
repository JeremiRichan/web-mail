-- Base commune : application, Postfix, Dovecot et Asterisk lisent les memes comptes
CREATE DATABASE IF NOT EXISTS mailly
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE mailly;

-- Domaines heberges : lus par Postfix (virtual_mailbox_domains)
CREATE TABLE IF NOT EXISTS domaine (
  id   INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  nom  VARCHAR(253) NOT NULL UNIQUE
) ENGINE=InnoDB;

-- Comptes : login = adresse mail ; maildir relatif a /var/vmail (Postfix et Dovecot)
CREATE TABLE IF NOT EXISTS utilisateur (
  id                 INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  domaine_id         INT UNSIGNED NOT NULL,
  login              VARCHAR(320) NOT NULL UNIQUE,
  email              VARCHAR(320) NOT NULL UNIQUE,
  mot_de_passe_hash  VARCHAR(255) NOT NULL,
  nom                VARCHAR(80)  NOT NULL,
  prenom             VARCHAR(80)  NOT NULL,
  maildir            VARCHAR(400) NOT NULL,
  actif              TINYINT(1)   NOT NULL DEFAULT 1,
  date_creation      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_utilisateur_domaine FOREIGN KEY (domaine_id) REFERENCES domaine(id),
  CONSTRAINT ck_maildir_slash CHECK (maildir LIKE '%/')
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS conversation (
  id             INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  type           ENUM('PRIVEE','GROUPE') NOT NULL,
  nom            VARCHAR(100) NULL,
  cle_privee     VARCHAR(40)  NULL UNIQUE,
  date_creation  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS participant (
  conversation_id  INT UNSIGNED NOT NULL,
  utilisateur_id   INT UNSIGNED NOT NULL,
  date_ajout       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (conversation_id, utilisateur_id),
  INDEX idx_participant_utilisateur (utilisateur_id),
  CONSTRAINT fk_participant_conversation FOREIGN KEY (conversation_id) REFERENCES conversation(id) ON DELETE CASCADE,
  CONSTRAINT fk_participant_utilisateur FOREIGN KEY (utilisateur_id) REFERENCES utilisateur(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS message_chat (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  conversation_id  INT UNSIGNED NOT NULL,
  expediteur_id    INT UNSIGNED NOT NULL,
  contenu          VARCHAR(4000) NOT NULL,
  date_envoi       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  lu               TINYINT(1) NOT NULL DEFAULT 0,
  INDEX idx_message_conversation (conversation_id, id),
  CONSTRAINT fk_message_conversation FOREIGN KEY (conversation_id) REFERENCES conversation(id) ON DELETE CASCADE,
  CONSTRAINT fk_message_expediteur FOREIGN KEY (expediteur_id) REFERENCES utilisateur(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS compte_sip (
  id              INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  utilisateur_id  INT UNSIGNED NOT NULL UNIQUE,
  extension       VARCHAR(20) NOT NULL UNIQUE,
  CONSTRAINT fk_sip_utilisateur FOREIGN KEY (utilisateur_id) REFERENCES utilisateur(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS appel (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  appelant_id  INT UNSIGNED NOT NULL,
  appele_id    INT UNSIGNED NOT NULL,
  debut        DATETIME NOT NULL,
  fin          DATETIME NULL,
  statut       ENUM('EN_COURS','TERMINE','MANQUE','REFUSE') NOT NULL,
  INDEX idx_appel_appelant (appelant_id, debut),
  INDEX idx_appel_appele (appele_id, debut),
  CONSTRAINT fk_appel_appelant FOREIGN KEY (appelant_id) REFERENCES utilisateur(id),
  CONSTRAINT fk_appel_appele FOREIGN KEY (appele_id) REFERENCES utilisateur(id)
) ENGINE=InnoDB;

-- Tables lues par Asterisk (PJSIP Realtime via ODBC)
CREATE TABLE IF NOT EXISTS ps_aors (
  id               VARCHAR(40) NOT NULL PRIMARY KEY,
  max_contacts     INT         NOT NULL DEFAULT 5,
  remove_existing  VARCHAR(3)  NOT NULL DEFAULT 'yes'
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ps_auths (
  id         VARCHAR(40) NOT NULL PRIMARY KEY,
  auth_type  VARCHAR(10) NOT NULL DEFAULT 'userpass',
  username   VARCHAR(40) NOT NULL,
  password   VARCHAR(80) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ps_endpoints (
  id            VARCHAR(40) NOT NULL PRIMARY KEY,
  transport     VARCHAR(40) NOT NULL DEFAULT 'transport-wss',
  aors          VARCHAR(200) NOT NULL,
  auth          VARCHAR(40)  NOT NULL,
  context       VARCHAR(40)  NOT NULL DEFAULT 'utilisateurs',
  disallow      VARCHAR(200) NOT NULL DEFAULT 'all',
  allow         VARCHAR(200) NOT NULL DEFAULT 'opus,ulaw,alaw,vp8',
  webrtc        VARCHAR(3)   NOT NULL DEFAULT 'yes',
  media_encryption VARCHAR(20) NOT NULL DEFAULT 'dtls',
  dtls_verify   VARCHAR(20) NOT NULL DEFAULT 'fingerprint',
  dtls_setup    VARCHAR(20) NOT NULL DEFAULT 'actpass',
  dtls_auto_generate_cert VARCHAR(3) NOT NULL DEFAULT 'yes',
  ice_support   VARCHAR(3)   NOT NULL DEFAULT 'yes',
  use_avpf      VARCHAR(3)   NOT NULL DEFAULT 'yes',
  rtcp_mux      VARCHAR(3)   NOT NULL DEFAULT 'yes',
  rtp_symmetric VARCHAR(3)   NOT NULL DEFAULT 'yes',
  force_rport   VARCHAR(3)   NOT NULL DEFAULT 'yes',
  rewrite_contact VARCHAR(3) NOT NULL DEFAULT 'yes',
  media_use_received_transport VARCHAR(3) NOT NULL DEFAULT 'yes',
  direct_media  VARCHAR(3)   NOT NULL DEFAULT 'no',
  callerid      VARCHAR(200) NULL
) ENGINE=InnoDB;

-- Aucun domaine par defaut : chaque domaine est cree a l'inscription (apres filtrage).
