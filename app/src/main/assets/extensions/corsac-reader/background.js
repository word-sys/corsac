// SPDX-License-Identifier: MPL-2.0
(function () {
  "use strict";

  const NATIVE_APP = "corsac-reader";
  let nativePort = null;

  function sendNative(payload) {
    if (nativePort) {
      try {
        nativePort.postMessage(payload);
        return;
      } catch (_err) {
        nativePort = null;
      }
    }
    try {
      browser.runtime.sendNativeMessage(NATIVE_APP, payload).catch(() => {});
    } catch (_err) {}
  }

  async function queryActiveTab(requestType) {
    try {
      const tabs = await browser.tabs.query({ active: true });
      const active = tabs && tabs[0];
      if (!active || typeof active.id !== "number") {
        return {
          type: requestType === "parse" ? "article" : "readerable",
          ok: false,
          readerable: false,
          error: "no_active_tab",
        };
      }
      return await browser.tabs.sendMessage(active.id, { type: requestType });
    } catch (_err) {
      return {
        type: requestType === "parse" ? "article" : "readerable",
        ok: false,
        readerable: false,
        error: "tab_message_failed",
      };
    }
  }

  try {
    browser.runtime.onMessage.addListener((message) => {
      if (
        message &&
        message.relay === true &&
        (message.type === "readerable" || message.type === "article")
      ) {
        const payload = Object.assign({}, message);
        delete payload.relay;
        sendNative(payload);
      }
      return undefined;
    });
  } catch (_err) {}

  try {
    nativePort = browser.runtime.connectNative(NATIVE_APP);
    nativePort.onMessage.addListener((message) => {
      if (!message || typeof message !== "object") {
        return;
      }
      if (message.type === "checkActiveTab") {
        queryActiveTab("check").then((res) => {
          if (res) {
            sendNative(res);
          }
        });
      } else if (message.type === "parseActiveTab") {
        queryActiveTab("parse").then((res) => {
          if (res) {
            sendNative(res);
          }
        });
      }
    });
    nativePort.onDisconnect.addListener(() => {
      nativePort = null;
    });
  } catch (_err) {
    nativePort = null;
  }
})();
