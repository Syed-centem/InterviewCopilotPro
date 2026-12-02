const STORAGE_KEY = "interview_copilot_web_v1";
const GEMINI_URL =
  "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse";

const DEMO_SCENARIOS = {
  behavioral: {
    question: "Tell me about a time you cut production latency under tight deadlines.",
    category: "BEHAVIORAL",
    anchors: [
      "1.8s -> 430ms p95 Latency",
      "Typed FGS + OkHttp WebSocket",
      "94% Fewer Background Drops"
    ],
    body: `[S] On our flagship Android voice assistant, p95 response lag hit 1.8s and Android 14 killed background captures mid-call.\n[T] I owned re-architecting the audio pipeline to achieve sub-500ms perceived latency without draining battery.\n[A] I moved AudioRecord capture into a dynamically typed Foreground Service, replaced polling REST calls with OkHttp WebSocket PCM streaming, and added speculative partial-transcript decoding.\n[R] We cut p95 latency from 1.8s to 430ms (76% faster) and reduced background kills by 94% across 10M+ MAU.`
  },
  technical: {
    question: "How do you prevent Android SpeechRecognizer's 5-second timeout and keep Gemini TTFB sub-second?",
    category: "TECHNICAL",
    anchors: [
      "120ms Auto-Restart + Watchdog",
      "Gemini Context Caching + SSE",
      "Latest-Wins Job Cancellation"
    ],
    body: `**TL;DR:** Pair a Main-looper restart state machine and 14s silent-stall watchdog for SpeechRecognizer with Gemini 2.5 Flash context caching and latest-wins coroutine cancellation.\n\n**3 Core Mechanisms:**\n1. **Resilient Restart Loop:** Intercept ERROR_SPEECH_TIMEOUT and ERROR_NO_MATCH, commit buffered partials, and relaunch listening in 120ms.\n2. **Context Caching:** Pin Resume + STAR Vault in v1beta/cachedContents when above token minimum, falling back seamlessly to systemInstruction.\n3. **Latest-Wins Cancellation:** Cancel any active Gemini streaming Job immediately on the next finalized interviewer utterance.\n\n**Trade-offs & Edge Cases:**\n- Rebuild the SpeechRecognizer instance on ERROR_RECOGNIZER_BUSY with 350ms backoff to avoid OEM audio lockups.`
  },
  coding: {
    question: "Write a thread-safe O(1) LRU Cache in Kotlin and state its complexity.",
    category: "CODING",
    anchors: [
      "Clarify Capacity & Concurrency",
      "HashMap + Doubly Linked List",
      "O(1) Get / Put, O(N) Space"
    ],
    body: `**Clarifying Questions:**\n- Should eviction happen strictly on capacity overflow, and do reads count as recency updates?\n- Do we need coroutine Mutex synchronization or single-threaded access?\n\n**Optimal Approach & Big-O:**\nCombine a HashMap<K, Node> with a sentinel doubly linked list for **O(1)** get/put time and **O(capacity)** space.\n\n\`\`\`kotlin\nclass LruCache<K, V>(private val capacity: Int) {\n    private val map = object : LinkedHashMap<K, V>(capacity, 0.75f, true) {\n        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =\n            size > capacity\n    }\n    @Synchronized fun get(key: K): V? = map[key]\n    @Synchronized fun put(key: K, value: V) { map[key] = value }\n}\n\`\`\``
  },
  smalltalk: {
    question: "Hey, can you hear me okay? Give me one second to share my screen.",
    category: "SMALL_TALK",
    anchors: [],
    body: ""
  }
};

const el = (id) => document.getElementById(id);

let recognition = null;
let isListening = false;
let autoScrollTimer = null;
let lastQuestion = "";
let lastAnswerBody = "";
let activeAbortController = null;

function loadState() {
  const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || "{}");
  if (saved.geminiKey) el("geminiKey").value = saved.geminiKey;
  if (saved.resumeText) el("resumeText").value = saved.resumeText;
  if (saved.jdText) el("jdText").value = saved.jdText;
  updateModeBadge();
}

function saveState() {
  localStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({
      geminiKey: el("geminiKey").value.trim(),
      resumeText: el("resumeText").value,
      jdText: el("jdText").value
    })
  );
  updateModeBadge();
}

function updateModeBadge() {
  const key = el("geminiKey").value.trim();
  const modeBadge = el("modeBadge");
  if (key) {
    modeBadge.textContent = "LIVE GEMINI 2.5 FLASH (BYOK)";
    modeBadge.style.color = "#34d399";
  } else {
    modeBadge.textContent = "INSTANT DEMO MODE (NO KEY NEEDED)";
    modeBadge.style.color = "#38bdf8";
  }
}

function appendTranscript(speaker, text, isPartial = false) {
  const box = el("transcriptBox");
  const existingPartial = el("partialLine");
  if (isPartial) {
    if (!existingPartial) {
      const div = document.createElement("div");
      div.id = "partialLine";
      div.style.color = "#94a3b8";
      div.innerHTML = `<strong style="color:#38bdf8">[INT]</strong> `;
      box.appendChild(div);
    }
    el("partialLine").innerHTML = `<strong style="color:#38bdf8">[INT]</strong> ${escapeHtml(text)}`;
  } else {
    if (existingPartial) existingPartial.remove();
    const div = document.createElement("div");
    const color = speaker === "YOU" ? "#a78bfa" : "#38bdf8";
    div.innerHTML = `<strong style="color:${color}">[${speaker}]</strong> ${escapeHtml(text)}`;
    box.appendChild(div);
  }
  box.scrollTop = box.scrollHeight;
}

function escapeHtml(str) {
  return str
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

function renderFormattedScript(body) {
  const container = el("scriptScroll");
  if (!body) {
    container.innerHTML = `<span style="color:#64748b">Waiting for answer stream…</span>`;
    return;
  }
  const codeRegex = /```[a-zA-Z]*\n?([\s\S]*?)```/g;
  let html = "";
  let lastIndex = 0;
  let match;
  while ((match = codeRegex.exec(body)) !== null) {
    if (match.index > lastIndex) {
      html += formatProse(body.slice(lastIndex, match.index));
    }
    html += `<pre class="code-card">${escapeHtml(match[1].trim())}</pre>`;
    lastIndex = codeRegex.lastIndex;
  }
  if (lastIndex < body.length) {
    html += formatProse(body.slice(lastIndex));
  }
  container.innerHTML = html;
}

function formatProse(text) {
  return text
    .split("\n")
    .map((line) => {
      const trimmed = line.trimStart();
      if (/^#{1,6}\s+/.test(trimmed)) {
        const heading = trimmed.replace(/^#{1,6}\s+/, "");
        return `<div class="hl" style="margin-top:4px;font-weight:800;">${formatInlineClean(heading)}</div>`;
      }
      if (/^[-*•]\s+/.test(trimmed)) {
        const item = trimmed.replace(/^[-*•]\s+/, "");
        return `<span style="color:#34d399;font-weight:700;">&bull;</span> ${formatInlineClean(item)}`;
      }
      return formatInlineClean(line);
    })
    .join("<br/>")
    .replace(/<div([^>]*)>(.*?)<\/div><br\/>/g, "<div$1>$2</div>");
}

function formatInlineClean(line) {
  return escapeHtml(line)
    .replace(/\[(S|T|A|R)\]/g, '<span class="star-tag">[$1]</span>')
    .replace(/\*\*([^*]+)\*\*/g, '<span class="hl">$1</span>')
    .replace(/`([^`]+)`/g, '<code style="color:#fbbf24;font-family:ui-monospace,monospace;">$1</code>')
    .replace(/\*([^*\n]+)\*/g, "<em>$1</em>")
    .replace(/\*\*/g, "")
    .replace(/`/g, "");
}

function parseStreamProtocol(raw) {
  const trimmed = raw.trimStart();
  if (/\[SUPPRESS\]/i.test(trimmed)) {
    return { category: "SMALL_TALK", suppressed: true, anchors: [], body: "" };
  }
  const catMatch = trimmed.match(/\[CATEGORY:\s*([A-Z_]+)\]/i);
  const category = catMatch ? catMatch[1].toUpperCase() : "GENERAL";
  const aIdx = trimmed.search(/\[ANCHORS\]/i);
  const sIdx = trimmed.search(/\[SCRIPT\]/i);
  let anchors = [];
  if (aIdx >= 0) {
    const end = sIdx > aIdx ? sIdx : trimmed.length;
    anchors = trimmed
      .slice(aIdx + 9, end)
      .split("\n")
      .map((l) => l.trim().replace(/^[-*•]\s*/, "").replace(/\*\*/g, "").replace(/`/g, "").trim())
      .filter((l) => l && !l.startsWith("["))
      .slice(0, 3);
  }
  let body = "";
  if (sIdx >= 0) body = trimmed.slice(sIdx + 8).trimStart();
  else if (aIdx < 0) body = trimmed.replace(/\[CATEGORY:[^\]]+\]/gi, "").trimStart();
  return { category, suppressed: category === "SMALL_TALK", anchors, body };
}

function updateHeroUI({ category, suppressed, anchors, body, latencyMs }) {
  const catEl = el("tpCategory");
  const ttfbEl = el("tpTtfb");
  const anchorsBox = el("anchorsBox");

  if (suppressed) {
    catEl.textContent = "SMALL_TALK • QUIET MODE";
    catEl.style.color = "#71717a";
    ttfbEl.textContent = "Suppressed";
    anchorsBox.style.display = "none";
    el("scriptScroll").innerHTML = `<span style="color:#52525b">Quiet Mode — Small talk automatically suppressed so your screen stays calm.</span>`;
    return;
  }

  catEl.textContent = category;
  catEl.style.color =
    category === "BEHAVIORAL" ? "#34d399" : category === "CODING" ? "#f59e0b" : "#38bdf8";
  ttfbEl.textContent = latencyMs ? `TTFB ${latencyMs}ms` : "Streaming…";

  if (anchors.length > 0) {
    anchorsBox.style.display = "flex";
    anchorsBox.innerHTML = anchors
      .map((a) => `<div class="anchor-item">&bull; ${escapeHtml(a)}</div>`)
      .join("");
  } else {
    anchorsBox.style.display = "none";
  }

  lastAnswerBody = body;
  renderFormattedScript(body);
}

async function runCopilotQuestion(question, { isFollowUp = false, imageBase64 = null, imageMime = null } = {}) {
  const clean = question.trim();
  if (!clean && !imageBase64) return;
  lastQuestion = clean || "Visual Snap & Solve";
  appendTranscript("INT", lastQuestion, false);

  const apiKey = el("geminiKey").value.trim();
  if (!apiKey) {
    await runDemoStream(clean, isFollowUp);
    return;
  }

  if (activeAbortController) activeAbortController.abort();
  activeAbortController = new AbortController();

  const start = performance.now();
  let firstTokenMs = null;
  let fullRaw = "";
  updateHeroUI({ category: "STREAMING", suppressed: false, anchors: [], body: "", latencyMs: null });

  const sysInstruction = `You are InterviewCopilot Pro on an OLED teleprompter.
STRICT FORMAT:
Line 1: [CATEGORY: BEHAVIORAL | TECHNICAL | CODING | SMALL_TALK]
If small talk/mic-check (and not forced), output [CATEGORY: SMALL_TALK]\\n[SUPPRESS] and stop.
Otherwise output:
[ANCHORS]
- <max 5 bold words>
- <max 5 bold words>
- <max 5 bold words>
[SCRIPT]
BEHAVIORAL: use [S], [T], [A], [R] grounded in Resume/JD metrics.
TECHNICAL: **TL;DR:** -> **3 Core Mechanisms:** -> **Trade-offs & Edge Cases:**.
CODING: **Clarifying Questions:** -> **Optimal Approach & Big-O:** -> fenced code block.

Candidate Resume:\n${el("resumeText").value}\n\nJob Description:\n${el("jdText").value}`;

  const userText = isFollowUp
    ? `Provide deeper architectural follow-up & edge cases for: ${lastQuestion}\nPrevious answer:\n${lastAnswerBody}`
    : imageBase64
    ? `Analyze this whiteboard/coding problem image and explain the optimal solution: ${lastQuestion}`
    : `Answer this interview question: ${lastQuestion}`;

  const parts = imageBase64
    ? [{ inlineData: { mimeType: imageMime || "image/jpeg", data: imageBase64 } }, { text: userText }]
    : [{ text: userText }];

  try {
    const resp = await fetch(`${GEMINI_URL}&key=${encodeURIComponent(apiKey)}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      signal: activeAbortController.signal,
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: sysInstruction }] },
        contents: [{ role: "user", parts }],
        generationConfig: { temperature: 0.35, maxOutputTokens: 1200 }
      })
    });

    if (!resp.ok) {
      const errText = await resp.text();
      throw new Error(`Gemini HTTP ${resp.status}: ${errText.slice(0, 140)}`);
    }

    const reader = resp.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";

    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split("\n");
      buffer = lines.pop() || "";
      for (const line of lines) {
        if (!line.startsWith("data:")) continue;
        const payload = line.slice(5).trim();
        if (!payload || payload === "[DONE]") continue;
        try {
          const parsedJson = JSON.parse(payload);
          const chunk = parsedJson?.candidates?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
          if (chunk) {
            if (firstTokenMs === null) firstTokenMs = Math.round(performance.now() - start);
            fullRaw += chunk;
            const parsed = parseStreamProtocol(fullRaw);
            updateHeroUI({ ...parsed, latencyMs: firstTokenMs });
          }
        } catch (_) {}
      }
    }
  } catch (err) {
    if (err.name !== "AbortError") {
      el("tpCategory").textContent = "ERROR";
      el("tpCategory").style.color = "#f87171";
      el("scriptScroll").innerHTML = `<span style="color:#f87171">${escapeHtml(err.message)}</span>`;
    }
  }
}

async function runDemoStream(question, isFollowUp) {
  const q = question.toLowerCase();
  let preset = DEMO_SCENARIOS.technical;
  if (q.includes("hear me") || q.includes("one second")) preset = DEMO_SCENARIOS.smalltalk;
  else if (q.includes("lru") || q.includes("code") || q.includes("algorithm") || q.includes("big-o")) preset = DEMO_SCENARIOS.coding;
  else if (q.includes("time you") || q.includes("conflict") || q.includes("deadline") || q.includes("latency")) preset = DEMO_SCENARIOS.behavioral;

  if (preset.category === "SMALL_TALK" && !isFollowUp) {
    updateHeroUI({ category: "SMALL_TALK", suppressed: true, anchors: [], body: "", latencyMs: 140 });
    return;
  }

  const bodyText = isFollowUp
    ? `${preset.body}\n\n**Follow-Up Deep Dive:**\n- Highlight graceful degradation when network RTT spikes above 1.2s.\n- Mention telemetry counters tracking p50/p95 TTFB in Room history.`
    : preset.body;

  const words = bodyText.split(" ");
  let acc = "";
  updateHeroUI({ category: preset.category, suppressed: false, anchors: preset.anchors, body: "", latencyMs: 185 });
  for (let i = 0; i < words.length; i += 3) {
    acc += (acc ? " " : "") + words.slice(i, i + 3).join(" ");
    updateHeroUI({ category: preset.category, suppressed: false, anchors: preset.anchors, body: acc, latencyMs: 185 });
    await new Promise((r) => setTimeout(r, 28));
  }
}

function toggleMic() {
  const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRec) {
    alert("Web Speech Recognition requires Chrome or Edge on desktop/Android. You can still type questions or click any preset chip!");
    return;
  }
  const btn = el("micBtn");
  const eq = el("eqBars");

  if (isListening && recognition) {
    isListening = false;
    recognition.stop();
    btn.textContent = "🎙 Start Live Mic";
    btn.classList.remove("btn-cyan");
    btn.classList.add("btn-primary");
    eq.classList.remove("live");
    el("sttLabel").textContent = "Standby";
    return;
  }

  recognition = new SpeechRec();
  recognition.continuous = true;
  recognition.interimResults = true;
  recognition.lang = "en-US";

  recognition.onstart = () => {
    isListening = true;
    btn.textContent = "■ Stop Mic";
    btn.classList.remove("btn-primary");
    btn.classList.add("btn-cyan");
    eq.classList.add("live");
    el("sttLabel").textContent = "Web Speech API Live";
  };

  recognition.onresult = (event) => {
    let interim = "";
    for (let i = event.resultIndex; i < event.results.length; i++) {
      const res = event.results[i];
      const text = res[0].transcript.trim();
      if (res.isFinal) {
        if (text.split(/\s+/).length >= 3) {
          runCopilotQuestion(text);
        }
      } else {
        interim += text + " ";
      }
    }
    if (interim.trim()) appendTranscript("INT", interim.trim(), true);
  };

  recognition.onerror = () => {
    el("sttLabel").textContent = "Mic paused / permission needed";
  };

  recognition.onend = () => {
    if (isListening) {
      try { recognition.start(); } catch (_) {}
    }
  };

  recognition.start();
}

function setupControls() {
  loadState();

  el("saveVaultBtn").addEventListener("click", () => {
    saveState();
    const btn = el("saveVaultBtn");
    btn.textContent = "Saved Locally ✓";
    setTimeout(() => (btn.textContent = "Save Key & Vault"), 1600);
  });

  el("micBtn").addEventListener("click", toggleMic);

  el("askBtn").addEventListener("click", () => {
    const q = el("questionInput").value;
    if (q.trim()) runCopilotQuestion(q);
  });

  el("questionInput").addEventListener("keydown", (e) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      el("askBtn").click();
    }
  });

  document.querySelectorAll("[data-preset]").forEach((chip) => {
    chip.addEventListener("click", () => {
      const key = chip.getAttribute("data-preset");
      const scenario = DEMO_SCENARIOS[key];
      if (!scenario) return;
      el("questionInput").value = scenario.question;
      runCopilotQuestion(scenario.question);
    });
  });

  el("followUpBtn").addEventListener("click", () => {
    if (lastQuestion) runCopilotQuestion(lastQuestion, { isFollowUp: true });
  });

  el("copyBtn").addEventListener("click", async () => {
    if (!lastAnswerBody) return;
    await navigator.clipboard.writeText(lastAnswerBody);
    el("copyBtn").textContent = "Copied ✓";
    setTimeout(() => (el("copyBtn").textContent = "Copy Script"), 1400);
  });

  el("snapInput").addEventListener("change", (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = String(reader.result || "");
      const [meta, b64] = dataUrl.split(",");
      const mime = meta.match(/data:(.*?);/)?.[1] || "image/jpeg";
      runCopilotQuestion("Solve the problem in this uploaded screenshot/whiteboard image.", {
        imageBase64: b64,
        imageMime: mime
      });
    };
    reader.readAsDataURL(file);
  });

  el("fontSlider").addEventListener("input", (e) => {
    const size = e.target.value;
    el("fontVal").textContent = `${size}px`;
    el("scriptScroll").style.fontSize = `${size}px`;
  });

  el("scrollSlider").addEventListener("input", (e) => {
    const speed = Number(e.target.value);
    el("scrollVal").textContent = speed === 0 ? "Off" : `${speed.toFixed(1)}x`;
    clearInterval(autoScrollTimer);
    if (speed > 0) {
      autoScrollTimer = setInterval(() => {
        const box = el("scriptScroll");
        if (box.scrollTop + box.clientHeight < box.scrollHeight) {
          box.scrollTop += Math.max(1, Math.round(speed * 1.4));
        }
      }, 40);
    }
  });

  // Lightbox for screenshot gallery
  const lb = el("lightbox");
  const lbImg = el("lightboxImg");
  document.querySelectorAll(".shot-card img").forEach((img) => {
    img.addEventListener("click", () => {
      lbImg.src = img.src;
      lb.classList.add("open");
    });
  });
  lb.addEventListener("click", () => lb.classList.remove("open"));
}

document.addEventListener("DOMContentLoaded", setupControls);
