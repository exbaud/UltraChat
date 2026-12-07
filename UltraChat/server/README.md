# UltraChat Proxy Server

Proxy HTTP minimaliste pour connecter le client J2ME UltraChat (MIDP 2.0 / CLDC 1.1) a l'API Gemini sans exposer de cle API dans le fichier `.jar`.

## Variables d'environnement

- `GEMINI_API_KEY` (obligatoire) : votre cle API Gemini.
- `PORT` (optionnel, defaut `80`) : port d'ecoute HTTP.
- `GEMINI_MODEL` (optionnel, defaut `gemini-4-hydrogen`).

## Important : HTTP (port 80) vs HTTPS (telephones 2008)

Les telephones de 2008 (Nokia S40/S60, Sony Ericsson, Samsung) ne supportent que SSLv3 / TLS 1.0 avec d'anciens algorithmes et rejettent les certificats TLS 1.2/1.3 modernes.

- **Sur un vrai telephone de 2008** : le proxy DOIT etre joignable en **HTTP simple sur le port 80** sans redirection forcee vers HTTPS.
  - Option A (recommandee) : VPS Linux (Oracle Free Tier, Hetzner, OVH, DigitalOcean) avec Node.js + Nginx en reverse proxy HTTP uniquement (port 80 -> `127.0.0.1:3000`), ou directement `setcap 'cap_net_bind_service=+ep' $(which node)` + `PORT=80 node index.js`.
  - Option B : Cloudflare en mode SSL Flexible / regle desactivant "Always Use HTTPS" vers votre serveur.
- **Sur l'emulateur Android J2ME Loader** : vous pouvez tester directement avec l'URL **HTTPS** fournie par Render ou Vercel.

## Demarrage local

```bash
cd server
npm install
PORT=3000 GEMINI_API_KEY="votre_cle" npm start
```

Test rapide :

```bash
curl http://localhost:3000/ping
curl -X POST http://localhost:3000/chat -d "m=Bonjour&h=&l=fr&n=250"
```
