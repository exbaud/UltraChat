require("dotenv").config();
const express = require("express");
const { GoogleGenAI, ThinkingLevel } = require("@google/genai");

const PORT = Number(process.env.PORT) || 80;
const MODEL = process.env.GEMINI_MODEL || "gemini-4-hydrogen";
const RATE_LIMIT_MAX = 20;
const RATE_LIMIT_WINDOW_MS = 60 * 1000;
const GEMINI_TIMEOUT_MS = 15000;

const app = express();
app.set("trust proxy", true);
app.use(express.urlencoded({ extended: false, limit: "16kb" }));

// Rate limiting simple en memoire par IP (20 req/min)
const ipBuckets = new Map();
setInterval(() => {
  const now = Date.now();
  for (const [ip, entry] of ipBuckets.entries()) {
    if (now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
      ipBuckets.delete(ip);
    }
  }
}, RATE_LIMIT_WINDOW_MS).unref();

function checkRateLimit(ip) {
  const now = Date.now();
  const key = ip || "unknown";
  let entry = ipBuckets.get(key);
  if (!entry || now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
    entry = { count: 1, windowStart: now };
    ipBuckets.set(key, entry);
    return true;
  }
  if (entry.count >= RATE_LIMIT_MAX) {
    return false;
  }
  entry.count += 1;
  return true;
}

function sendPlain(res, status, ok, text) {
  res.status(status);
  res.setHeader("Content-Type", "text/plain; charset=utf-8");
  const prefix = ok ? "OK" : "ERR";
  res.send(prefix + "\n" + String(text || "").trim());
}

function cleanResponse(raw, maxLen) {
  if (!raw) return "";
  let s = String(raw);

  // Remplacer les liens markdown [texte](url) par texte
  s = s.replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, "$1");
  // Remplacer les URLs longues (> 40 chars)
  s = s.replace(/https?:\/\/\S{40,}/g, "[lien]");
  // Retirer le markdown courant (*, #, `, _, ~)
  s = s.replace(/[`*_~#>]+/g, "");
  // Retirer listes a puces markdown en debut de ligne
  s = s.replace(/^\s*[-+]\s+/gm, "- ");
  // Retirer emojis et symboles hors Latin/ASCII etendus
  s = s.replace(/[\u{1F000}-\u{1FAFF}\u{2600}-\u{27BF}\u{FE00}-\u{FE0F}\u{200D}]/gu, "");
  // Normaliser espaces et retours ligne
  s = s.replace(/\r\n/g, "\n").replace(/\n{3,}/g, "\n\n").replace(/[ \t]{2,}/g, " ").trim();

  // Troncature intelligente sur fin de phrase (et sous la limite 1900 octets du client J2ME)
  const limit = Math.max(80, Math.min(Number(maxLen) || 250, 1200));
  if (s.length > limit) {
    let slice = s.slice(0, limit);
    let cut = -1;
    const minCut = Math.floor(limit * 0.45);
    for (let i = slice.length - 1; i >= minCut; i--) {
      const ch = slice[i];
      if (ch === "." || ch === "!" || ch === "?") {
        cut = i + 1;
        break;
      }
    }
    if (cut !== -1) {
      s = slice.slice(0, cut).trim();
    } else {
      const lastSpace = slice.lastIndexOf(" ");
      if (lastSpace > minCut) {
        s = slice.slice(0, lastSpace).trim() + "...";
      } else {
        s = slice.slice(0, Math.max(1, limit - 3)).trim() + "...";
      }
    }
  }

  // Garantie finale pour tenir dans le buffer de 2000 octets du client
  while (Buffer.byteLength(s, "utf8") > 1900 && s.length > 20) {
    s = s.slice(0, s.length - 20).trim() + "...";
  }

  return s;
}

function buildConversationContents(historyRaw, currentMsg) {
  const contents = [];
  if (historyRaw && typeof historyRaw === "string") {
    const parts = historyRaw.split("\u0001");
    for (const part of parts) {
      const item = part.trim();
      if (!item) continue;
      if (item.startsWith("U:")) {
        const text = item.slice(2).trim();
        if (text) contents.push({ role: "user", parts: [{ text }] });
      } else if (item.startsWith("A:")) {
        const text = item.slice(2).trim();
        if (text) contents.push({ role: "model", parts: [{ text }] });
      }
    }
  }
  contents.push({ role: "user", parts: [{ text: currentMsg }] });
  return contents;
}

function getClientIp(req) {
  const fwd = req.headers["x-forwarded-for"];
  if (typeof fwd === "string" && fwd.length > 0) {
    return fwd.split(",")[0].trim();
  }
  return req.ip || (req.socket && req.socket.remoteAddress) || "unknown";
}

app.get("/ping", (_req, res) => {
  res.status(200);
  res.setHeader("Content-Type", "text/plain; charset=utf-8");
  res.send("OK");
});

app.post("/chat", async (req, res) => {
  const ip = getClientIp(req);
  if (!checkRateLimit(ip)) {
    return sendPlain(res, 200, false, "Trop de requetes (max 20/min)");
  }

  const msg = typeof req.body.m === "string" ? req.body.m.trim() : "";
  const hist = typeof req.body.h === "string" ? req.body.h : "";
  const lang = req.body.l === "en" ? "en" : "fr";
  const maxLen = Math.max(80, Math.min(parseInt(req.body.n, 10) || 250, 1000));

  if (!msg) {
    return sendPlain(res, 200, false, lang === "en" ? "Empty message" : "Message vide");
  }

  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    return sendPlain(res, 200, false, "Cle GEMINI_API_KEY absente");
  }

  const systemInstruction =
    lang === "en"
      ? `You are UltraChat, a concise assistant for a 2008 feature phone. Reply in English, plain text only, no markdown, no asterisks, no backticks, no emojis, no special symbols, max ${maxLen} characters.`
      : `Tu es UltraChat, un assistant concis pour telephone portable de 2008. Reponds en francais, uniquement en texte brut, sans markdown, sans asterisques, sans backticks, sans emojis, sans caracteres speciaux, maximum ${maxLen} caracteres.`;

  const ai = new GoogleGenAI({
    apiKey,
    httpOptions: {
      headers: {
        "User-Agent": "aistudio-build",
      },
    },
  });

  const contents = buildConversationContents(hist, msg);

  let timer;
  try {
    const timeoutPromise = new Promise((_, reject) => {
      timer = setTimeout(() => reject(new Error("PROXY_TIMEOUT")), GEMINI_TIMEOUT_MS);
    });

    const config = {
      systemInstruction,
    };
    if (ThinkingLevel && ThinkingLevel.LOW) {
      config.thinkingConfig = { thinkingLevel: ThinkingLevel.LOW };
    }

    const aiPromise = ai.models.generateContent({
      model: MODEL,
      contents,
      config,
    });

    const response = await Promise.race([aiPromise, timeoutPromise]);
    clearTimeout(timer);

    const cleaned = cleanResponse(response && response.text ? response.text : "", maxLen);
    if (!cleaned) {
      return sendPlain(res, 200, false, lang === "en" ? "Empty AI reply" : "Reponse IA vide");
    }
    return sendPlain(res, 200, true, cleaned);
  } catch (err) {
    clearTimeout(timer);
    if (err && err.message === "PROXY_TIMEOUT") {
      return sendPlain(res, 200, false, lang === "en" ? "AI timeout (15s)" : "Delai IA depasse (15s)");
    }
    return sendPlain(res, 200, false, lang === "en" ? "AI service error" : "Erreur service IA");
  }
});

app.use((_req, res) => {
  sendPlain(res, 404, false, "Route inconnue");
});

if (require.main === module) {
  app.listen(PORT, "0.0.0.0", () => {
    console.log(`UltraChat proxy listening on port ${PORT} (model: ${MODEL})`);
  });
}

module.exports = app;
module.exports.cleanResponse = cleanResponse;
module.exports.buildConversationContents = buildConversationContents;
module.exports.checkRateLimit = checkRateLimit;
