// SPDX-License-Identifier: MPL-2.0
(function () {
  "use strict";

  const NATIVE_APP = "corsacReader";
  let lastUrl = null;
  let lastReaderable = null;
  let nativePort = null;

  function checkReaderable() {
    try {
      return (
        typeof isProbablyReaderable === "function" &&
        Boolean(isProbablyReaderable(document))
      );
    } catch (_err) {
      return false;
    }
  }

  function countWords(text) {
    if (!text) {
      return 0;
    }
    const trimmed = String(text).trim();
    if (!trimmed) {
      return 0;
    }
    return trimmed.split(/\s+/).filter(Boolean).length;
  }

  function parseArticle() {
    try {
      if (typeof Readability !== "function") {
        return {
          type: "article",
          ok: false,
          url: location.href,
          error: "readability_unavailable",
        };
      }
      const clone = document.cloneNode(true);
      const article = new Readability(clone).parse();
      if (!article || !article.content) {
        return {
          type: "article",
          ok: false,
          url: location.href,
          error: "not_readerable",
        };
      }
      const rawText =
        article.textContent || String(article.content).replace(/<[^>]+>/g, " ");
      const wordCount = countWords(rawText);
      return {
        type: "article",
        ok: true,
        url: location.href,
        title: article.title || document.title || "",
        byline: article.byline || "",
        siteName: article.siteName || "",
        excerpt: article.excerpt || "",
        content: article.content,
        dir: article.dir || document.dir || "",
        lang: article.lang || document.documentElement.lang || "",
        length: article.length || 0,
        wordCount: wordCount,
      };
    } catch (_err) {
      return {
        type: "article",
        ok: false,
        url: location.href,
        error: "not_readerable",
      };
    }
  }

  function sendToNative(payload) {
    if (nativePort) {
      try {
        nativePort.postMessage(payload);
        return;
      } catch (_err) {
        nativePort = null;
      }
    }
    try {
      browser.runtime
        .sendMessage(Object.assign({ relay: true }, payload))
        .catch(() => {});
    } catch (_err) {}
  }

  function reportReaderable(force) {
    const url = location.href;
    const readerable = checkReaderable();
    if (!force && url === lastUrl && readerable === lastReaderable) {
      return;
    }
    lastUrl = url;
    lastReaderable = readerable;
    sendToNative({
      type: "readerable",
      readerable: readerable,
      url: url,
    });
  }

  try {
    nativePort = browser.runtime.connectNative(NATIVE_APP);
    nativePort.onMessage.addListener((message) => {
      if (!message || typeof message !== "object") {
        return;
      }
      if (message.type === "check") {
        reportReaderable(true);
      } else if (message.type === "parse") {
        sendToNative(parseArticle());
      }
    });
    nativePort.onDisconnect.addListener(() => {
      nativePort = null;
    });
  } catch (_err) {
    nativePort = null;
  }

  try {
    browser.runtime.onMessage.addListener((message) => {
      if (!message || typeof message !== "object") {
        return undefined;
      }
      if (message.type === "check") {
        return Promise.resolve({
          type: "readerable",
          readerable: checkReaderable(),
          url: location.href,
        });
      }
      if (message.type === "parse") {
        return Promise.resolve(parseArticle());
      }
      return undefined;
    });
  } catch (_err) {}

  window.addEventListener("pageshow", () => {
    reportReaderable(true);
  });

  reportReaderable(true);
})();
